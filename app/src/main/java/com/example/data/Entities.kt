package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "missions")
data class MissionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val frequencyHz: Long,
    val modulation: String = "NFM",
    val antennaType: String = "YAGI_3EL",
    val isActive: Boolean = true,
    val notes: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "bearings",
    foreignKeys = [
        ForeignKey(
            entity = MissionEntity::class,
            parentColumns = ["id"],
            childColumns = ["missionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("missionId")]
)
data class BearingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val missionId: Long,
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val gpsAccuracyM: Float,
    val bearingTrueDeg: Float,
    val magneticDeclinationDeg: Float,
    val antennaOffsetDeg: Float,
    val rssiDbm: Float,
    val snrDb: Float,
    val beamwidthDeg: Float = 45f,
    val isBidirectional: Boolean = false,
    val huntMode: String = "PEAK",
    val confidenceLabel: String = "Med",
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "breadcrumbs",
    foreignKeys = [
        ForeignKey(
            entity = MissionEntity::class,
            parentColumns = ["id"],
            childColumns = ["missionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("missionId")]
)
data class BreadcrumbEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val missionId: Long,
    val latitude: Double,
    val longitude: Double,
    val rssiDbm: Float?,
    val snrDb: Float?,
    val gpsAccuracyM: Float,
    val timestampMs: Long = System.currentTimeMillis()
)
