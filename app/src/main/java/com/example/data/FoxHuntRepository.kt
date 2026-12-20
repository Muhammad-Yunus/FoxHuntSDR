package com.example.data

import kotlinx.coroutines.flow.Flow

class FoxHuntRepository(
    private val missionDao: MissionDao,
    private val bearingDao: BearingDao,
    private val breadcrumbDao: BreadcrumbDao
) {
    val allMissions: Flow<List<MissionEntity>> = missionDao.observeAllMissions()
    val activeMission: Flow<MissionEntity?> = missionDao.observeActiveMission()
    val allBearings: Flow<List<BearingEntity>> = bearingDao.observeAllBearings()

    fun observeBearings(missionId: Long): Flow<List<BearingEntity>> =
        bearingDao.observeBearingsForMission(missionId)

    fun observeBreadcrumbs(missionId: Long): Flow<List<BreadcrumbEntity>> =
        breadcrumbDao.observeBreadcrumbsForMission(missionId)

    suspend fun ensureDefaultMission(): MissionEntity {
        val count = missionDao.getMissionCount()
        if (count == 0) {
            val defaultMission = MissionEntity(
                name = "FoxHunt Mission #1",
                frequencyHz = 145_500_000L,
                modulation = "NFM",
                antennaType = "YAGI_3EL",
                isActive = true,
                notes = "Primary 2m VHF foxhunt session."
            )
            val id = missionDao.insertMission(defaultMission)
            return defaultMission.copy(id = id)
        }
        return missionDao.getMissionById(1L) ?: MissionEntity(
            name = "FoxHunt Mission #1",
            frequencyHz = 145_500_000L
        )
    }

    suspend fun createMission(name: String, frequencyHz: Long, modulation: String, antennaType: String): Long {
        val id = missionDao.insertMission(
            MissionEntity(
                name = name.trim().ifBlank { "FoxHunt Mission" },
                frequencyHz = frequencyHz,
                modulation = modulation,
                antennaType = antennaType,
                isActive = true
            )
        )
        missionDao.setActiveMission(id)
        return id
    }

    suspend fun setActiveMission(missionId: Long) = missionDao.setActiveMission(missionId)

    suspend fun updateMission(mission: MissionEntity) = missionDao.updateMission(mission)

    suspend fun deleteMission(missionId: Long) = missionDao.deleteMission(missionId)

    suspend fun insertBearing(bearing: BearingEntity): Long = bearingDao.insertBearing(bearing)

    suspend fun deleteBearing(bearingId: Long) = bearingDao.deleteBearing(bearingId)

    suspend fun insertBreadcrumb(breadcrumb: BreadcrumbEntity): Long =
        breadcrumbDao.insertBreadcrumb(breadcrumb)

    suspend fun clearBreadcrumbs(missionId: Long) = breadcrumbDao.clearForMission(missionId)
}
