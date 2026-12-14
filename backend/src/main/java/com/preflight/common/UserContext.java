package com.preflight.common;

/**
 * 当前登录用户上下文。由 AuthInterceptor 在请求进入时填充，请求结束时清理。
 */
public class UserContext {

    private static final ThreadLocal<CurrentUser> HOLDER = new ThreadLocal<>();

    public static void set(CurrentUser user) {
        HOLDER.set(user);
    }

    public static CurrentUser get() {
        CurrentUser u = HOLDER.get();
        if (u == null) {
            throw BizException.unauthorized("未登录");
        }
        return u;
    }

    public static CurrentUser getOrNull() {
        return HOLDER.get();
    }

    public static Long id() {
        return get().getId();
    }

    public static boolean isTeacher() {
        return "TEACHER".equals(get().getRole()) || "ADMIN".equals(get().getRole());
    }

    public static void requireTeacher() {
        if (!isTeacher()) {
            throw BizException.forbidden("需要教师权限");
        }
    }

    public static void clear() {
        HOLDER.remove();
    }

    /**
     * 登录用户快照。
     */
    @lombok.Data
    public static class CurrentUser {
        private Long id;
        private String email;
        private String name;
        private String role;
    }
}
