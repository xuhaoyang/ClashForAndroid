package com.github.kr328.clash.service;

import com.github.kr328.clash.service.IClashEventObserver;
import com.github.kr328.clash.service.IClashEventService;
import com.github.kr328.clash.service.IClashProfileService;
import com.github.kr328.clash.service.IClashSettingService;
import com.github.kr328.clash.callback.IUrlTestCallback;
import com.github.kr328.clash.core.event.ProcessEvent;
import com.github.kr328.clash.core.model.ProxyPacket;
import com.github.kr328.clash.core.model.GeneralPacket;

interface IClashService {
    // Services
    IClashEventService getEventService();
    IClashProfileService getProfileService();
    IClashSettingService getSettingService();

    // Status
    ProcessEvent getCurrentProcessStatus();
    boolean isTunActive();

    // Control
    void setSelectProxy(String proxy, String selected);
    void startTunDevice(in ParcelFileDescriptor fd, int mtu);
    void stopTunDevice();
    void start();
    void stop();
    void setMode(String mode);
    void setIPv6Enabled(boolean enabled);
    void reloadProfile();
    String validateProfile(String path);
    String getLastProfileError();

    // Query
    ProxyPacket queryAllProxies();
    GeneralPacket queryGeneral();
    void startUrlTest(in String[] proxies, IUrlTestCallback callback);
    String queryProxiesJson();
    String queryModeProxies();
}
