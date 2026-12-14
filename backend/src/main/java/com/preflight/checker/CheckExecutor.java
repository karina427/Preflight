package com.preflight.checker;

import java.nio.file.Path;

/**
 * 检查执行器策略接口。
 *
 * 新增检查类型只需实现本接口并注册为 Spring Bean（见 CheckerRegistry），
 * 调度器不需要改一行代码 —— 这是本项目的可扩展性设计。
 */
public interface CheckExecutor {

    /** 该执行器支持的检查类型 */
    String type();

    /**
     * 执行一条检查。
     *
     * @param spec 检查项定义
     * @param workspace 该次提交解压后的工作目录（所有相对路径以此为根）
     */
    CheckOutcome execute(CheckSpec spec, Path workspace);
}
