package com.accountingapp.domain.location

/** A position on earth in degrees. The app never shows it and never sends it off the device. */
data class GeoPoint(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0) { "Latitude must be -90 to 90: $latitude" }
        require(longitude in -180.0..180.0) { "Longitude must be -180 to 180: $longitude" }
    }
}
