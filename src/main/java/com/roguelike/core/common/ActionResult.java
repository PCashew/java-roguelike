package com.roguelike.core.common;

/** 沿用成员 D 协议的操作结果；成功时 reason 为空。 */
public record ActionResult(boolean success, String reason) {
    public static ActionResult ok() {
        return new ActionResult(true, "");
    }

    public static ActionResult fail(String reason) {
        return new ActionResult(false, reason == null ? "" : reason);
    }
}
