package com.github.kr328.clash.service;

import com.github.kr328.clash.service.data.ClashProfileEntity;

interface IClashProfileService {
    ClashProfileEntity[] queryProfiles();
    void setActiveProfile(int id);
    void addProfile(in ClashProfileEntity profile);
    void removeProfile(int id);
    void updateProfile(int id, String name);
    void updateProfileToken(int id, String token);
    void updateProfileSubscriptionInfo(int id, long expireTime, long usedTraffic, long totalTraffic, long lastUpdate);
    ClashProfileEntity queryActiveProfile();
}
