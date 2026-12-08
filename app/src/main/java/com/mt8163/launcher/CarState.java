package com.mt8163.launcher;

/** Independent demo/CANBUS targets, with no dependencies on Android or graphics. */
public final class CarState {
    public enum Panel {
        FRONT_LEFT, FRONT_RIGHT, REAR_LEFT, REAR_RIGHT, TRUNK
    }

    private int openPanels;
    private boolean headlights, parkingLights, highBeam, frontFog, rearFog;
    private boolean hazards, turnLeft, turnRight;
    private long blinkStartedAt;

    public boolean isOpen(Panel panel) {
        return (openPanels & (1 << panel.ordinal())) != 0;
    }

    public void setOpen(Panel panel, boolean open) {
        int bit = 1 << panel.ordinal();
        openPanels = open ? openPanels | bit : openPanels & ~bit;
    }

    public void setAllDoorsOpen(boolean open) {
        for (Panel panel : Panel.values()) {
            if (panel != Panel.TRUNK) setOpen(panel, open);
        }
    }

    public boolean areHeadlightsOn() { return headlights; }
    public void setHeadlights(boolean on) { headlights = on; }

    public boolean areParkingLightsOn() { return parkingLights; }
    public void setParkingLights(boolean on) { parkingLights = on; }

    public boolean arePlateLightsOn() { return parkingLights; }
    /** Compatibility alias: plate lighting always follows position lamps. */
    public void setPlateLights(boolean on) { setParkingLights(on); }

    public boolean isHighBeamOn() { return highBeam; }
    public void setHighBeam(boolean on) { highBeam = on; }
    public boolean isFrontFogOn() { return frontFog; }
    public void setFrontFog(boolean on) { frontFog = on; }
    public boolean isRearFogOn() { return rearFog; }
    public void setRearFog(boolean on) { rearFog = on; }

    public boolean areHazardsOn() { return hazards; }
    public boolean isBlinking() { return hazards || turnLeft || turnRight; }

    public void setHazards(boolean on, long nowMs) {
        boolean active = isBlinking();
        hazards = on;
        if (!active && isBlinking()) blinkStartedAt = nowMs;
    }

    public void setTurnLeft(boolean on, long nowMs) {
        boolean active = isBlinking();
        turnLeft = on;
        if (!active && isBlinking()) blinkStartedAt = nowMs;
    }

    public void setTurnRight(boolean on, long nowMs) {
        boolean active = isBlinking();
        turnRight = on;
        if (!active && isBlinking()) blinkStartedAt = nowMs;
    }

    private boolean blinkOn(long nowMs) {
        return Math.max(0L, nowMs - blinkStartedAt) % 1000L < 500L;
    }

    public boolean isLeftTurnLit(long nowMs) {
        return (hazards || turnLeft) && blinkOn(nowMs);
    }

    public boolean isRightTurnLit(long nowMs) {
        return (hazards || turnRight) && blinkOn(nowMs);
    }

    public boolean areHazardLampsLit(long nowMs) {
        return hazards && blinkOn(nowMs);
    }

    public long nextBlinkDelay(long nowMs) {
        return 500L - Math.max(0L, nowMs - blinkStartedAt) % 500L;
    }
}
