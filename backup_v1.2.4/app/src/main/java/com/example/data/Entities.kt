package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.HeroOrigin

@Entity(tableName = "player_profile")
data class PlayerProfileEntity(
    @PrimaryKey val id: Int = 1,
    val gold: Int = 60,
    val iron: Int = 8,
    val selectedOrigin: String = HeroOrigin.MAN_AT_ARMS.name,
    val bestFloor: Int = 0,
    val totalRuns: Int = 0,
    val totalKills: Int = 0
) {
    fun originEnum(): HeroOrigin =
        HeroOrigin.entries.firstOrNull { it.name == selectedOrigin } ?: HeroOrigin.MAN_AT_ARMS
}

@Entity(tableName = "forge_upgrades")
data class ForgeUpgradeEntity(
    @PrimaryKey val upgradeKey: String,
    val level: Int = 0
)

@Entity(tableName = "run_records")
data class RunRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val origin: String,
    val floorReached: Int,
    val kills: Int,
    val totalDamage: Int,
    val goldEarned: Int,
    val ironEarned: Int,
    val causeOfEnd: String,
    val weaponName: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "active_run")
data class ActiveRunEntity(
    @PrimaryKey val id: Int = 1,
    val floor: Int,
    val origin: String,
    val payloadJson: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val sfxEnabled: Boolean = true,
    val sfxVolume: Float = 0.8f,
    val hapticsEnabled: Boolean = true
)
