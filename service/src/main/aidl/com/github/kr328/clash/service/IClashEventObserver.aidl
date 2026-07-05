package com.github.kr328.clash.service;

import com.github.kr328.clash.core.event.ProcessEvent;
import com.github.kr328.clash.core.event.LogEvent;
import com.github.kr328.clash.core.event.ErrorEvent;
import com.github.kr328.clash.core.event.SpeedEvent;
import com.github.kr328.clash.core.event.BandwidthEvent;
import com.github.kr328.clash.core.event.ProfileChangedEvent;
import com.github.kr328.clash.core.event.ProfileReloadEvent;

interface IClashEventObserver {
    void onProcessEvent(in ProcessEvent event);
    void onLogEvent(in LogEvent event);
    void onErrorEvent(in ErrorEvent event);
    void onSpeedEvent(in SpeedEvent event);
    void onBandwidthEvent(in BandwidthEvent event);
    void onProfileChanged(in ProfileChangedEvent event);
    void onProfileReloaded(in ProfileReloadEvent event);
}
