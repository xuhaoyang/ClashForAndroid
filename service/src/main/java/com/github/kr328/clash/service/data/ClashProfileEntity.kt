package com.github.kr328.clash.service.data

import android.net.Uri
import android.os.Parcel
import android.os.Parcelable
import androidx.room.*
import com.github.kr328.clash.core.serialization.Parcels
import kotlinx.serialization.Serializable

@Entity(tableName = "profiles")
@Serializable
data class ClashProfileEntity(
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "token") val token: String,
    @ColumnInfo(name = "file") val file: String,
    @ColumnInfo(name = "active") val active: Boolean,
    @ColumnInfo(name = "last_update") val lastUpdate: Long,
    @ColumnInfo(name = "expire_time") val expireTime: Long,
    @ColumnInfo(name = "used_traffic") val usedTraffic: Long,
    @ColumnInfo(name = "total_traffic") val totalTraffic: Long,
    @ColumnInfo(name = "id") @PrimaryKey(autoGenerate = true) val id: Int = 0
) : Parcelable {
    override fun writeToParcel(parcel: Parcel, flags: Int) {
        Parcels.dump(serializer(), this, parcel)
    }

    override fun describeContents(): Int {
        return 0
    }

    companion object {
        fun fileToken(content: String): String {
            return "file|$content"
        }

        fun urlToken(content: String): String {
            return "url|$content"
        }

        fun isFileToken(token: String): Boolean {
            return token.startsWith("file|")
        }

        fun isUrlToken(token: String): Boolean {
            return token.startsWith("url|")
        }

        fun getUrl(token: String): String {
            return token.removePrefix("url|")
        }

        @JvmField
        val CREATOR = object : Parcelable.Creator<ClashProfileEntity> {
            override fun createFromParcel(parcel: Parcel): ClashProfileEntity {
                return Parcels.load(serializer(), parcel)
            }

            override fun newArray(size: Int): Array<ClashProfileEntity?> {
                return arrayOfNulls(size)
            }
        }

        fun parseSubscriptionInfo(content: String): SubscriptionInfo {
            var expireTime: Long = 0
            var usedTraffic: Long = 0
            var totalTraffic: Long = 0

            try {
                val lines = content.split("\n")
                for (line in lines) {
                    val trimmed = line.trim()
                    if (trimmed.startsWith("#")) {
                        val comment = trimmed.substring(1).trim()

                        val expireMatch = Regex("expire[=:](\\d+)").find(comment.lowercase())
                        if (expireMatch != null) {
                            expireTime = expireMatch.groupValues[1].toLongOrNull() ?: 0
                        }

                        val usedMatch = Regex("(?:used|upload|download)[=:](\\d+)").find(comment.lowercase())
                        if (usedMatch != null) {
                            usedTraffic = usedMatch.groupValues[1].toLongOrNull() ?: 0
                        }

                        val totalMatch = Regex("(?:total|traffic)[=:](\\d+)").find(comment.lowercase())
                        if (totalMatch != null) {
                            totalTraffic = totalMatch.groupValues[1].toLongOrNull() ?: 0
                        }
                    }
                }

                if (expireTime == 0L && usedTraffic == 0L && totalTraffic == 0L) {
                    android.util.Log.w("ClashProfileEntity", "No subscription info found in config")
                } else {
                    android.util.Log.i("ClashProfileEntity", "Parsed subscription info - expireTime: $expireTime, usedTraffic: $usedTraffic, totalTraffic: $totalTraffic")
                }
            } catch (e: Exception) {
                android.util.Log.w("ClashProfileEntity", "Failed to parse subscription info", e)
            }

            return SubscriptionInfo(expireTime, usedTraffic, totalTraffic)
        }
    }

    data class SubscriptionInfo(
        val expireTime: Long,
        val usedTraffic: Long,
        val totalTraffic: Long
    )
}