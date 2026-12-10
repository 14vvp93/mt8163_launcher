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
    static final float DEFAULT_YAW=-35f;
    private float yaw=DEFAULT_YAW;
    private int wheelSpeedKph=0;
    private boolean reverse, brake;
    public synchronized int getWheelSpeedKph() { return wheelSpeedKph; }
    private double wheelPhase;
    private long wheelStamp=-1;
    private void advanceWheels(long now) {
        if(wheelStamp>=0) wheelPhase=(wheelPhase+(reverse?1:-1)*wheelSpeedKph/3.6/.325*Math.max(0,now-wheelStamp)/1000.0*180.0/Math.PI)%360.0;
        wheelStamp=now;
    }
    public synchronized void setWheelSpeedKph(int value,long now) { advanceWheels(now); wheelSpeedKph=Math.max(0,Math.min(220,value)); }
    public synchronized float getWheelAngle(long now) { advanceWheels(now); return (float)wheelPhase; }
    public synchronized boolean isBrakeOn() { return brake; }
    public synchronized void setBrake(boolean on) { brake=on; }
    public synchronized boolean isReverseOn() { return reverse; }
    public synchronized void setReverse(boolean on,long now) { advanceWheels(now); reverse=on; }

    public synchronized float getYaw() { return yaw; }
    public synchronized void rotate(float delta) { yaw=(yaw+delta)%360f; }
    synchronized void setYaw(float angle) { yaw=angle%360f; }
    static float homeDelta(float angle) { return (DEFAULT_YAW-angle+540f)%360f-180f; }
    public synchronized boolean isTurnLeftOn() { return turnLeft; }
    public synchronized boolean isTurnRightOn() { return turnRight; }

    public synchronized boolean isOpen(Panel panel) {
        return (openPanels & (1 << panel.ordinal())) != 0;
    }

    public synchronized boolean areCabinDoorsOpen() {
        return (openPanels & ~(1 << Panel.TRUNK.ordinal())) != 0;
    }

    public synchronized void setOpen(Panel panel, boolean open) {
        int bit = 1 << panel.ordinal();
        openPanels = open ? openPanels | bit : openPanels & ~bit;
    }

    public synchronized void setAllDoorsOpen(boolean open) {
        for (Panel panel : Panel.values()) {
            if (panel != Panel.TRUNK) setOpen(panel, open);
        }
    }

    public synchronized boolean areHeadlightsOn() { return headlights; }
    public synchronized void setHeadlights(boolean on) { headlights = on; }

    public synchronized boolean areParkingLightsOn() { return parkingLights; }
    public synchronized void setParkingLights(boolean on) { parkingLights = on; }

    public synchronized boolean arePlateLightsOn() { return parkingLights; }
    /** Compatibility alias: plate lighting always follows position lamps. */
    public synchronized void setPlateLights(boolean on) { setParkingLights(on); }

    public synchronized boolean isHighBeamOn() { return highBeam; }
    public synchronized void setHighBeam(boolean on) { highBeam = on; }
    public synchronized boolean isFrontFogOn() { return frontFog; }
    public synchronized void setFrontFog(boolean on) { frontFog = on; }
    public synchronized boolean isRearFogOn() { return rearFog; }
    public synchronized void setRearFog(boolean on) { rearFog = on; }

    public synchronized boolean areHazardsOn() { return hazards; }
    public synchronized boolean isBlinking() { return hazards || turnLeft || turnRight; }

    public synchronized void setHazards(boolean on, long nowMs) {
        boolean active = isBlinking();
        hazards = on;
        if (!active && isBlinking()) blinkStartedAt = nowMs;
    }

    public synchronized void setTurnLeft(boolean on, long nowMs) {
        boolean active = isBlinking();
        turnLeft = on;
        if (!active && isBlinking()) blinkStartedAt = nowMs;
    }

    public synchronized void setTurnRight(boolean on, long nowMs) {
        boolean active = isBlinking();
        turnRight = on;
        if (!active && isBlinking()) blinkStartedAt = nowMs;
    }

    private boolean blinkOn(long nowMs) {
        return Math.max(0L, nowMs - blinkStartedAt) % 1000L < 500L;
    }

    public synchronized boolean isLeftTurnLit(long nowMs) {
        return (hazards || turnLeft) && blinkOn(nowMs);
    }

    public synchronized boolean isRightTurnLit(long nowMs) {
        return (hazards || turnRight) && blinkOn(nowMs);
    }

    public synchronized boolean areHazardLampsLit(long nowMs) {
        return hazards && blinkOn(nowMs);
    }

    public synchronized long nextBlinkDelay(long nowMs) {
        return 500L - Math.max(0L, nowMs - blinkStartedAt) % 500L;
    }
}
