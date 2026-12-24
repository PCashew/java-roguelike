package com.roguelike.core.entity;

public abstract class AbstractEntity implements Updatable, Collidable {
    protected double x, y, width, height;
    protected boolean alive = true;

    protected AbstractEntity(double x, double y, double width, double height) {
        this.x = x; this.y = y; this.width = width; this.height = height;
    }

    public boolean isAlive() { return alive; }
    public void destroy() { this.alive = false; }
    @Override public double getX() { return x; }
    @Override public double getY() { return y; }
    @Override public double getWidth() { return width; }
    @Override public double getHeight() { return height; }
    public void setPosition(double x, double y) { this.x = x; this.y = y; }
}