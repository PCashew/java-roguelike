package com.roguelike.core.engine;

public class FloatingText {
    private double x, y;
    private final String text;
    private final String colorHex;
    private double lifeTime = 0.85;

    public FloatingText(double x, double y, String text) {
        this(x, y, text, "#f8fafc");
    }

    public FloatingText(double x, double y, String text, String colorHex) {
        this.x = x;
        this.y = y;
        this.text = text;
        this.colorHex = colorHex == null ? "#f8fafc" : colorHex;
    }

    public boolean update(double dt) {
        this.y -= 32.0 * dt;
        this.lifeTime -= dt;
        return this.lifeTime > 0;
    }

    public String getText() { return text; }
    public String getColorHex() { return colorHex; }
    public double getX() { return x; }
    public double getY() { return y; }
    public double getLifeTime() { return lifeTime; }
}
