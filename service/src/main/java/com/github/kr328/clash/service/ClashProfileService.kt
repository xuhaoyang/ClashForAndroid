package com.github.kr328.clash.service

import android.content.Context
import android.content.Intent
import com.github.kr328.clash.service.data.ClashDatabase
import com.github.kr328.clash.service.data.ClashProfileEntity
import com.github.kr328.clash.service.data.ClashProfileProxyEntity

class ClashProfileService(ctx: Context, private val master: Master) :
    IClashProfileService.Stub() {
    interface Master {
        fun preformProfileChanged()
    }

    private val context = ctx.applicationContext

    private fun sendProfileChangedBroadcast() {
        context.sendBroadcast(
            Intent(Constants.CLASH_PROFILE_CHANGED_ACTION)
                .setPackage(context.packageName)
        )
    }
    private val profileDao by lazy {
        ClashDatabase.getInstance(context).openClashProfileDao()
    }
    private val profileProxyDao by lazy {
        ClashDatabase.getInstance(context).openClashProfileProxyDao()
    }

    override fun removeProfile(id: Int) {
        profileDao.removeProfile(id)

        master.preformProfileChanged()
        sendProfileChangedBroadcast()
    }

    override fun addProfile(profile: ClashProfileEntity?) {
        require(profile != null)

        val insertedId = profileDao.addProfile(profile)
        if (profile.active && insertedId > 0) {
            // Imports are inserted as active=true. Clear any previous active row
            // and make the newly imported profile the one the core loads next.
            profileDao.setActiveProfile(insertedId.toInt())
        }

        master.preformProfileChanged()
        sendProfileChangedBroadcast()
    }

    override fun queryActiveProfile(): ClashProfileEntity? {
        return profileDao.queryActiveProfile()
    }

    override fun setActiveProfile(id: Int) {
        profileDao.setActiveProfile(id)

        master.preformProfileChanged()
        sendProfileChangedBroadcast()
    }

    override fun queryProfiles(): Array<ClashProfileEntity> {
        return profileDao.queryProfiles()
    }

    override fun updateProfile(id: Int, name: String) {
        profileDao.updateProfile(id, name)
        
        master.preformProfileChanged()
        sendProfileChangedBroadcast()
    }

    override fun updateProfileToken(id: Int, token: String) {
        profileDao.updateProfileToken(id, token)
        
        master.preformProfileChanged()
        sendProfileChangedBroadcast()
    }

    override fun updateProfileSubscriptionInfo(id: Int, expireTime: Long, usedTraffic: Long, totalTraffic: Long, lastUpdate: Long) {
        profileDao.updateProfileSubscriptionInfo(id, expireTime, usedTraffic, totalTraffic, lastUpdate)
        
        master.preformProfileChanged()
        sendProfileChangedBroadcast()
    }

    fun queryProfileSelected(id: Int): Map<String, String> {
        return profileProxyDao.querySelectedForProfile(id).map {
            it.proxy to it.selected
        }.toMap()
    }

    fun setCurrentProfileProxy(proxy: String, selected: String) {
        val active = profileDao.queryActiveProfile() ?: return

        profileProxyDao.setSelectedForProfile(ClashProfileProxyEntity(active.id, proxy, selected))
    }

    fun removeCurrentProfileProxy(proxies: List<String>) {
        val active = profileDao.queryActiveProfile() ?: return

        profileProxyDao.removeSelectedForProfile(active.id, proxies)
    }
}
