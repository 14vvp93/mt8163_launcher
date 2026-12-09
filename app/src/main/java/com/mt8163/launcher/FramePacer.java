package com.mt8163.launcher;

/** Adaptive frame budget with hysteresis. Pure Java, no GPU stalls or timers. */
final class FramePacer {
    private static final int[] INTERVALS={33,50,66};
    private int tier, slow, fast;

    int interval() { return INTERVALS[tier]; }
    void reset() { tier=slow=fast=0; }

    void sample(long submitMs,long frameGapMs) {
        int budget=interval();
        if(frameGapMs<=0||frameGapMs>250) { slow=fast=0; return; }
        if(submitMs>budget*.82f || frameGapMs>budget*1.45f) {
            fast=0;
            if(++slow>=6) {
                if(tier<INTERVALS.length-1) tier++;
                slow=0;
            }
        } else {
            slow=0;
            if(tier>0 && submitMs<INTERVALS[tier-1]*.55f && frameGapMs<budget*1.15f) {
                if(++fast>=45) { tier--; fast=0; }
            } else fast=0;
        }
    }
}
