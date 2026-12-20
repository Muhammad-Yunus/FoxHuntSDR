package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MissionDao {
    @Query("SELECT * FROM missions ORDER BY createdAtMs DESC")
    fun observeAllMissions(): Flow<List<MissionEntity>>

    @Query("SELECT * FROM missions WHERE isActive = 1 ORDER BY createdAtMs DESC LIMIT 1")
    fun observeActiveMission(): Flow<MissionEntity?>

    @Query("SELECT * FROM missions WHERE id = :id LIMIT 1")
    suspend fun getMissionById(id: Long): MissionEntity?

    @Query("SELECT COUNT(*) FROM missions")
    suspend fun getMissionCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMission(mission: MissionEntity): Long

    @Update
    suspend fun updateMission(mission: MissionEntity)

    @Query("UPDATE missions SET isActive = CASE WHEN id = :missionId THEN 1 ELSE 0 END")
    suspend fun setActiveMission(missionId: Long)

    @Query("DELETE FROM missions WHERE id = :missionId")
    suspend fun deleteMission(missionId: Long)
}

@Dao
interface BearingDao {
    @Query("SELECT * FROM bearings WHERE missionId = :missionId ORDER BY timestampMs ASC")
    fun observeBearingsForMission(missionId: Long): Flow<List<BearingEntity>>

    @Query("SELECT * FROM bearings ORDER BY timestampMs DESC")
    fun observeAllBearings(): Flow<List<BearingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBearing(bearing: BearingEntity): Long

    @Query("DELETE FROM bearings WHERE id = :bearingId")
    suspend fun deleteBearing(bearingId: Long)
}

@Dao
interface BreadcrumbDao {
    @Query("SELECT * FROM breadcrumbs WHERE missionId = :missionId ORDER BY timestampMs ASC")
    fun observeBreadcrumbsForMission(missionId: Long): Flow<List<BreadcrumbEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBreadcrumb(breadcrumb: BreadcrumbEntity): Long

    @Query("DELETE FROM breadcrumbs WHERE missionId = :missionId")
    suspend fun clearForMission(missionId: Long)
}
