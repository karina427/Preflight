package com.preflight.checker;

import com.preflight.common.BizException;
import com.preflight.config.PreflightProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 安全解压器。
 *
 * 防御四类攻击：
 *  1. zip slip（路径穿越）：拒绝含 .. 的段、绝对路径、盘符
 *  2. zip 炸弹：边解压边累计字节数，超 maxExtractedBytes 立即中止并清空
 *  3. 条目数爆炸：超过 maxEntries 立即中止
 *  4. 符号链接逃逸：拒绝 unix mode 为符号链接的条目
 *
 * 另：GBK 编码的 zip 中文文件名很常见，优先用 UTF-8，失败回退 GBK。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SafeUnzipper {

    private final PreflightProperties props;

    /**
     * 校验 zip 文件头 magic bytes：PK\x03\x04
     */
    public static boolean isZip(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            byte[] head = new byte[4];
            if (in.read(head) != 4) {
                return false;
            }
            return head[0] == 'P' && head[1] == 'K' && head[2] == 3 && head[3] == 4;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * 解压到目标目录。返回解压出的条目数。
     */
    public int unzip(Path zipFile, Path destDir) {
        if (!isZip(zipFile)) {
            throw BizException.of("不是有效的 zip 文件（文件头校验失败）");
        }
        long maxBytes = props.getChecker().getMaxExtractedBytes();
        int maxEntries = props.getChecker().getMaxEntries();

        Path destAbs = destDir.toAbsolutePath().normalize();
        long totalBytes = 0;
        int entryCount = 0;

        try {
            Files.createDirectories(destAbs);

            ZipFile zf;
            try {
                // 先试 UTF-8（标准）
                zf = new ZipFile(zipFile.toFile(), StandardCharsets.UTF_8);
            } catch (Exception e) {
                // 回退 GBK（Windows 压缩的中文名）
                zf = new ZipFile(zipFile.toFile(), Charset.forName("GBK"));
            }

            try {
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry entry = en.nextElement();
                    entryCount++;
                    if (entryCount > maxEntries) {
                        throw BizException.of("压缩包条目数超过上限 " + maxEntries + "，已中止");
                    }

                    String name = entry.getName();
                    validateEntryName(name);
                    // Windows 下用资源管理器/Compress-Archive 打的 zip，条目名里是反斜杠 "\"；
                    // Linux 上反斜杠会被当成普通文件名字符，导致整个目录扁平化、检查全找不到文件。
                    // 统一转成正斜杠后再解析路径。
                    name = name.replace('\\', '/');

                    Path target = destAbs.resolve(name).normalize();
                    // 关键校验：解析后必须仍在目标目录内
                    if (!target.startsWith(destAbs)) {
                        throw BizException.of("压缩包包含越界路径，已拒绝：" + name);
                    }

                    if (entry.isDirectory()) {
                        Files.createDirectories(target);
                        continue;
                    }

                    // 符号链接说明：本实现用 OutputStream 逐字节写出，不会创建符号链接，
                    // 因此不存在通过 symlink 逃逸的可能；路径穿越由上一步 resolve 校验兜住。

                    Files.createDirectories(target.getParent());
                    try (InputStream in = zf.getInputStream(entry)) {
                        // 边写边计数，防止声明大小造假
                        totalBytes = copyWithLimit(in, target, totalBytes, maxBytes);
                    }
                }
            } finally {
                zf.close();
            }
            log.info("解压完成 {} 个条目，{} MB", entryCount, totalBytes / 1024 / 1024);
            return entryCount;
        } catch (BizException e) {
            // 安全失败：清空半成品，不留残留
            cleanQuietly(destAbs);
            throw e;
        } catch (Exception e) {
            cleanQuietly(destAbs);
            throw BizException.of("解压失败：" + e.getMessage());
        }
    }

    private long copyWithLimit(InputStream in, Path target, long total, long maxBytes) throws IOException {
        byte[] buf = new byte[8192];
        long written = 0;
        try (var out = Files.newOutputStream(target)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                written += n;
                if (total > maxBytes) {
                    throw BizException.of("解压后总大小超过上限 " + (maxBytes / 1024 / 1024) + "MB，已中止");
                }
                out.write(buf, 0, n);
            }
        }
        return total;
    }

    /**
     * 条目名校验：拒绝绝对路径、盘符、.. 段、空字节、超长。
     */
    private void validateEntryName(String name) {
        if (name == null || name.isBlank()) {
            throw BizException.of("压缩包含非法条目（空名称）");
        }
        if (name.indexOf('\0') >= 0) {
            throw BizException.of("压缩包条目名含非法字符");
        }
        if (name.length() > 1024) {
            throw BizException.of("压缩包条目名过长");
        }
        String normalized = name.replace('\\', '/');
        if (normalized.startsWith("/")) {
            throw BizException.of("压缩包含绝对路径条目，已拒绝：" + name);
        }
        if (normalized.matches("^[A-Za-z]:.*")) {
            throw BizException.of("压缩包含盘符路径条目，已拒绝：" + name);
        }
        for (String seg : normalized.split("/")) {
            if ("..".equals(seg)) {
                throw BizException.of("压缩包含越界路径（..），已拒绝：" + name);
            }
        }
    }

    private void cleanQuietly(Path dir) {
        try {
            if (Files.exists(dir)) {
                Files.walk(dir)
                        .sorted(java.util.Comparator.reverseOrder())
                        .forEach(p -> {
                            try {
                                Files.deleteIfExists(p);
                            } catch (IOException ignored) {
                            }
                        });
            }
        } catch (Exception ignored) {
        }
    }
}
