package com.mt8163.launcher;

/** Independent demo/CANBUS targets, with no dependencies on Android or graphics. */
public final class CarState {
    public enum Panel {
        FRONT_LEFT, FRONT_RIGHT, REAR_LEFT, REAR_RIGHT, TRUNK
    }

    private int openPanels;
    private boolean headlights, parkingLights, plateLights, hazards;
    private long hazardsStartedAt;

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

    public boolean arePlateLightsOn() { return plateLights; }
    public void setPlateLights(boolean on) { plateLights = on; }

    public boolean areHazardsOn() { return hazards; }

    /** Use a monotonic clock, e.g. SystemClock.elapsedRealtime(). */
    public void setHazards(boolean on, long nowMs) {
        if (on && !hazards) hazardsStartedAt = nowMs;
        hazards = on;
    }

    /** Both sides blink together: 500 ms on, 500 ms off. */
    public boolean areHazardLampsLit(long nowMs) {
        return hazards && Math.max(0L, nowMs - hazardsStartedAt) % 1000L < 500L;
    }
}
