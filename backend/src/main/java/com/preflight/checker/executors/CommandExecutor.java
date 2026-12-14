package com.preflight.checker.executors;

import com.preflight.checker.CheckExecutor;
import com.preflight.checker.CheckOutcome;
import com.preflight.checker.CheckSpec;
import com.preflight.config.PreflightProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * command 检查执行器 —— 本项目最核心、也最需要讲安全的一类。
 *
 * 安全策略（四层）：
 *  1. 命令在清单发布时已被黑名单过滤（SpecParser）
 *  2. 命令以 argv 数组传给 ProcessBuilder，不经 shell，杜绝管道/分号注入
 *  3. cwd 必须在提交包内（路径穿越校验）
 *  4. Docker 开启时，在容器内执行：--network none、限内存/CPU、只挂载工作目录、超时强杀
 *
 * 降级：Docker 未开启时，命令直接在本机执行（白名单命令 + 超时强杀），
 * 并在输出中明确标注"未启用隔离执行"，让学生和教师知道当前的风险等级。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CommandExecutor implements CheckExecutor {

    private final PreflightProperties props;

    @Override
    public String type() {
        return "command";
    }

    @Override
    public CheckOutcome execute(CheckSpec spec, Path workspace) {
        if (spec.getRun() == null || spec.getRun().isBlank()) {
            return CheckOutcome.skipped("未配置 run 命令");
        }

        List<String> tokens = com.preflight.checker.SpecParser.tokenize(spec.getRun());
        if (tokens.isEmpty()) {
            return CheckOutcome.skipped("命令为空");
        }

        // 解析工作目录
        Path root = workspace.toAbsolutePath().normalize();
        Path cwd = root;
        if (spec.getCwd() != null && !spec.getCwd().isBlank() && !".".equals(spec.getCwd())) {
            cwd = root.resolve(spec.getCwd()).normalize();
            if (!cwd.startsWith(root)) {
                return CheckOutcome.fail(0, "工作目录越界: " + spec.getCwd(), "清单中的 cwd 必须位于提交包内");
            }
            if (!cwd.toFile().isDirectory()) {
                return CheckOutcome.fail(0, "工作目录不存在: " + spec.getCwd(),
                        spec.getHint() != null ? spec.getHint() : "确认提交包中是否包含该目录");
            }
        }

        int timeoutSec = spec.getTimeout() != null ? spec.getTimeout() : 300;
        boolean useDocker = props.getChecker().isDockerEnabled();

        List<String> actualCmd;
        if (useDocker) {
            actualCmd = wrapWithDocker(tokens, cwd, root, timeoutSec);
        } else {
            // 非沙箱模式：先把命令名解析成真实可执行文件。
            // Windows 上 mvn 实际是 mvn.cmd，ProcessBuilder 无法直接执行，
            // 必须用 cmd.exe /c 包裹，否则会报 CreateProcess error=2。
            Path exe = resolveExecutable(tokens.get(0));
            if (exe == null) {
                return CheckOutcome.skipped("执行环境缺少命令 '" + tokens.get(0)
                        + "'，该检查未执行（不计入通过率分母）。请在服务器安装后重跑。");
            }
            actualCmd = new ArrayList<>();
            String exeName = exe.getFileName().toString().toLowerCase();
            boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
            if (windows && (exeName.endsWith(".cmd") || exeName.endsWith(".bat"))) {
                actualCmd.add("cmd.exe");
                actualCmd.add("/c");
            }
            actualCmd.add(exe.toString());
            actualCmd.addAll(tokens.subList(1, tokens.size()));
        }

        long start = System.currentTimeMillis();
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(actualCmd);
            pb.directory(cwd.toFile());
            pb.redirectErrorStream(true);
            // 清理可能干扰的环境变量，避免子进程继承服务的敏感配置
            pb.environment().remove("DB_PASSWORD");
            pb.environment().remove("JWT_SECRET");
            pb.environment().remove("AI_API_KEY");

            // Maven 相关环境修正（真实踩坑）：
            // 学生工程的 mvn 默认写 ~/.m2，在受限账户或只读家目录下会 AccessDenied。
            // 这里强制指向一个可写的仓库目录。
            // 注意：MAVEN_OPTS 只接受 JVM 参数，-B/-q 这类 Maven 参数放进去会
            // 报 "Unrecognized option: -B"，必须走 MAVEN_ARGS。
            String repo = System.getenv("PREFLIGHT_M2_REPO");
            StringBuilder jvmOpts = new StringBuilder("-Dstyle.color=never");
            if (repo != null && !repo.isBlank()) {
                jvmOpts.append(" -Dmaven.repo.local=").append(repo);
            }
            pb.environment().put("MAVEN_OPTS", jvmOpts.toString());
            pb.environment().put("MAVEN_ARGS", "-B -Dstyle.color=never");

            process = pb.start();
            StringBuilder out = new StringBuilder();
            final int limit = 8000;

            final Process p = process;
            final CheckSpec sp = spec;
            final int tmo = timeoutSec;

            // 后台模式：读输出，匹配 expect_output 后立即判通过并终止
            if (Boolean.TRUE.equals(spec.getBackground()) && spec.getExpectOutput() != null) {
                Pattern pat = Pattern.compile(spec.getExpectOutput());
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    long deadline = System.currentTimeMillis() + tmo * 1000L;
                    while ((line = r.readLine()) != null) {
                        if (out.length() < limit) {
                            out.append(line).append('\n');
                        }
                        if (pat.matcher(line).find()) {
                            p.destroyForcibly();
                            int ms = (int) (System.currentTimeMillis() - start);
                            return CheckOutcome.pass(ms, "匹配到预期输出: " + line.trim());
                        }
                        if (System.currentTimeMillis() > deadline) {
                            break;
                        }
                    }
                }
                p.destroyForcibly();
                int ms = (int) (System.currentTimeMillis() - start);
                return CheckOutcome.fail(ms,
                        "在 " + tmo + "s 内未匹配到预期输出: " + spec.getExpectOutput()
                                + "\n--- 实际输出（尾部） ---\n" + tail(out.toString(), 1500),
                        spec.getHint() != null ? spec.getHint() : "检查启动日志，看是否有报错或端口占用");
            }

            // 常规模式：读取全部输出，等待退出
            Thread reader = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        if (out.length() < limit) {
                            out.append(line).append('\n');
                        }
                    }
                } catch (Exception ignored) {
                    // 进程被强杀时读流会中断，忽略
                }
            });
            reader.setDaemon(true);
            reader.start();

            boolean finished = p.waitFor(tmo, TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                p.waitFor(5, TimeUnit.SECONDS);
                int ms = (int) (System.currentTimeMillis() - start);
                return CheckOutcome.fail(ms,
                        "执行超时（" + tmo + "s），已强制终止\n--- 输出（尾部） ---\n" + tail(out.toString(), 1500),
                        spec.getHint() != null ? spec.getHint() : "该检查耗时过长，可能是死循环、等待输入或依赖下载卡住");
            }
            reader.join(2000);

            int exitCode = p.exitValue();
            int ms = (int) (System.currentTimeMillis() - start);
            int expectExit = spec.getExpectExit() != null ? spec.getExpectExit() : 0;
            String output = out.toString();
            String tag = useDocker ? "" : "[注意] 本次为无隔离执行（未启用 Docker）\n";

            if (exitCode != expectExit) {
                return CheckOutcome.fail(ms,
                        tag + "退出码 " + exitCode + "（期望 " + expectExit + "）\n--- 输出 ---\n" + tail(output, 1800),
                        spec.getHint() != null ? spec.getHint() : "查看输出中的第一条错误，通常是版本或依赖问题");
            }

            // 期望输出校验
            if (spec.getExpectOutput() != null) {
                Pattern pat = Pattern.compile(spec.getExpectOutput());
                if (!pat.matcher(output).find()) {
                    return CheckOutcome.fail(ms,
                            tag + "退出码正确但未匹配到预期输出: " + spec.getExpectOutput()
                                    + "\n--- 输出 ---\n" + tail(output, 1800),
                            spec.getHint());
                }
            }

            return CheckOutcome.pass(ms, tag + "退出码 0，耗时 " + (ms / 1000.0) + "s\n" + tail(output, 800));
        } catch (Exception e) {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
            int ms = (int) (System.currentTimeMillis() - start);
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return CheckOutcome.fail(ms, "执行异常: " + msg, spec.getHint());
        }
    }

    /**
     * 用 Docker 包裹命令。
     * 容器内工作目录固定 /work，只挂载提交包；无网络；限 1 核 512MB。
     */
    private List<String> wrapWithDocker(List<String> tokens, Path cwd, Path root, int timeoutSec) {
        Path rel = root.relativize(cwd);
        String containerWork = rel.toString().isBlank()
                ? "/work"
                : "/work/" + rel.toString().replace('\\', '/');

        List<String> cmd = new ArrayList<>();
        cmd.add("docker");
        cmd.add("run");
        cmd.add("--rm");
        cmd.add("--network");
        cmd.add("none");
        cmd.add("--memory");
        cmd.add("512m");
        cmd.add("--cpus");
        cmd.add("1");
        cmd.add("--pids-limit");
        cmd.add("256");
        cmd.add("-v");
        cmd.add(root.toAbsolutePath() + ":/work");
        cmd.add("-w");
        cmd.add(containerWork);
        cmd.add("--entrypoint");
        cmd.add(tokens.get(0));
        cmd.add(props.getChecker().getDockerImage());
        cmd.addAll(tokens.subList(1, tokens.size()));
        return cmd;
    }

    private static String tail(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : "..." + s.substring(s.length() - max);
    }

    /**
     * 解析命令名为真实可执行文件路径。
     * Windows 上要补 .exe/.cmd/.bat 后缀；含路径分隔符的按路径判断，否则在 PATH 中查找。
     *
     * @return 找到返回绝对路径，找不到返回 null
     */
    private static Path resolveExecutable(String head) {
        if (head == null || head.isBlank()) {
            return null;
        }
        // 带路径的：直接判断（Windows 也补后缀）
        if (head.contains("/") || head.contains("\\") || head.matches("^[A-Za-z]:.*")) {
            boolean win = System.getProperty("os.name").toLowerCase().contains("win");
            if (win) {
                // 注意：maven 的 bin 下同时有 mvn（Unix shell 脚本）与 mvn.cmd，
                // 必须先试带扩展名的，否则会拿到 shell 脚本报 error=193。
                for (String ext : List.of(".exe", ".cmd", ".bat")) {
                    Path pe = Path.of(head + ext);
                    if (java.nio.file.Files.isRegularFile(pe)) {
                        return pe.toAbsolutePath();
                    }
                }
            }
            Path p = Path.of(head);
            if (java.nio.file.Files.isRegularFile(p)) {
                return p.toAbsolutePath();
            }
            return null;
        }

        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return null;
        }
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        List<String> candidates = new ArrayList<>();
        if (windows) {
            // Windows 优先带扩展名的可执行文件
            candidates.add(head + ".exe");
            candidates.add(head + ".cmd");
            candidates.add(head + ".bat");
            candidates.add(head);
        } else {
            candidates.add(head);
        }
        for (String dir : pathEnv.split(java.io.File.pathSeparator)) {
            if (dir == null || dir.isBlank()) {
                continue;
            }
            for (String cand : candidates) {
                try {
                    Path p = Path.of(dir, cand);
                    if (java.nio.file.Files.isRegularFile(p)) {
                        return p.toAbsolutePath();
                    }
                } catch (Exception ignored) {
                    // 非法路径段，跳过
                }
            }
        }
        return null;
    }
}
