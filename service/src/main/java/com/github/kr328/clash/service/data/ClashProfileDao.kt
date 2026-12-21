package com.github.kr328.clash.service.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ClashProfileDao {
    @Query("UPDATE profiles SET active = CASE WHEN id = :id THEN 1 ELSE 0 END")
    fun setActiveProfile(id: Int)

    @Query("SELECT * FROM profiles WHERE active = 1 LIMIT 1")
    fun queryActiveProfile(): ClashProfileEntity?

    @Query("SELECT * FROM profiles")
    fun queryProfiles(): Array<ClashProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun addProfile(profile: ClashProfileEntity): Long

    @Query("DELETE FROM profiles WHERE id = :id")
    fun removeProfile(id: Int)

    @Query("UPDATE profiles SET name = :name WHERE id = :id")
    fun updateProfile(id: Int, name: String)

    @Query("UPDATE profiles SET token = :token WHERE id = :id")
    fun updateProfileToken(id: Int, token: String)

    @Query("UPDATE profiles SET expire_time = :expireTime, used_traffic = :usedTraffic, total_traffic = :totalTraffic, last_update = :lastUpdate WHERE id = :id")
    fun updateProfileSubscriptionInfo(id: Int, expireTime: Long, usedTraffic: Long, totalTraffic: Long, lastUpdate: Long)
}
