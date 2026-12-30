package com.example.handyman

data class Review(
    val reviewId: String = "",
    val jobId: String = "",
    val customerId: String = "",
    val handymanId: String = "",
    val rating: Float = 0f,
    val comment: String = "",
    val timestamp: String = "",
    val reviewerType: String = "customer" // "customer" or "handyman"
)

/** One review per side per job. The database rules require this id. */
fun reviewIdFor(jobId: String, reviewerType: String) = "${jobId}_$reviewerType"
