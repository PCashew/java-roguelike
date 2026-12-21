package com.roguelike.core.weapon;

/** C 的临时协议。价格由 D 根据目录单独计算。 */
public record UpgradeRequest(String optionId, int quantity) {
    public UpgradeRequest {
        if (optionId == null || optionId.isBlank() || quantity <= 0) {
            throw new IllegalArgumentException("Expected an option ID and a positive quantity");
        }
    }
}
