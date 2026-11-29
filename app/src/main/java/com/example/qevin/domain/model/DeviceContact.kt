package com.example.qevin.domain.model

/**
 * A person saved in the phone's address book. [numbers] are already in
 * international format ("+" followed by digits); numbers that could not be
 * normalised safely are not included.
 */
data class DeviceContact(
    val id: Long,
    val name: String,
    val numbers: List<String>
)