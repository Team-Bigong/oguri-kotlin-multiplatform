package com.bigong.oguri.domain.repository

import com.bigong.oguri.domain.model.TravelPlan
import com.bigong.oguri.domain.model.TravelPlanDetails
import com.bigong.oguri.domain.model.TravelPlanSummary
import com.bigong.oguri.domain.model.TravelUsageActivity
import com.bigong.oguri.domain.model.TravelVisitChange

interface TravelPlanRepository {
    suspend fun recordActivity(
        planId: String,
        kind: TravelUsageActivity,
    )

    suspend fun list(): List<TravelPlanSummary>

    suspend fun resume(): TravelPlanSummary?

    suspend fun recordView(
        planId: String,
        dayNumber: Int,
    )

    suspend fun create(
        requestId: String,
        details: TravelPlanDetails,
    ): TravelPlanSummary

    suspend fun create(
        requestId: String,
        details: TravelPlanDetails,
        recommendationFlowId: String?,
    ): TravelPlanSummary = create(requestId, details)

    suspend fun get(planId: String): TravelPlan

    suspend fun getIfChanged(
        planId: String,
        knownRevision: Long,
    ): TravelPlan? = get(planId).takeUnless { it.revision == knownRevision }

    suspend fun changeVisit(
        planId: String,
        requestId: String,
        change: TravelVisitChange,
    ): TravelPlan
}
