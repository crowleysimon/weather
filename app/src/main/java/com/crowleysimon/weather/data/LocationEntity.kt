package com.crowleysimon.weather.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "locations")
data class LocationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val admin1: String?,
    val latitude: Double,
    val longitude: Double,
    val timezone: String,
    val order: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
)

/**
 * The place's name with its state or region, matching the label the add search used.
 * Two Australian suburbs can share a name (Richmond in NSW and Tasmania), so the
 * name alone cannot tell the user which forecast a row or header selects.
 */
val LocationEntity.placeLabel: String
    get() = admin1?.takeIf { it.isNotBlank() }?.let { "$name, $it" } ?: name
