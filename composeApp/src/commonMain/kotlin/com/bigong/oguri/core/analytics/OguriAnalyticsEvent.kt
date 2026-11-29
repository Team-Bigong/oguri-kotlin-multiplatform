package com.bigong.oguri.core.analytics

object OguriAnalyticsEvent {
    const val HOME_ADVERTISEMENT_CLICKED = "home_advertisement_clicked"
    const val HOME_RANK_TOGGLE_CLICKED = "home_rank_toggle_clicked"
    const val PLACE_DETAIL_EXPERIENCE_CLICKED = "place_detail_experience_clicked"
    const val PLACE_DETAIL_FLIGHT_CLICKED = "place_detail_flight_clicked"
    const val CALENDAR_PERIOD_DETAIL_CLICKED = "calendar_period_detail_clicked"
    const val CALENDAR_LEAVE_DAYS_CHANGED = "calendar_leave_days_changed"
    const val PLACE_DETAIL_PHOTO_DETAIL_CLICKED = "place_detail_photo_detail_clicked"
    const val APP_FOREGROUNDED = "app_foregrounded"
    const val SCREEN_VIEWED = "screen_viewed"
    const val SEARCH_SUBMITTED = "search_submitted"
    const val APP_INSTALLATION_OBSERVED = "app_installation_observed"
    const val APP_ENTRY_OBSERVED = "app_entry_observed"
    const val APP_SESSION_STARTED = "app_session_started"
    const val APP_ENGAGEMENT_RECORDED = "app_engagement_recorded"
    const val SHARE_CLICKED = "share_clicked"
}

object OguriAnalyticsProperty {
    const val RANK = "rank"
    const val AD_INDEX = "ad_index"
    const val AD_PLATFORM = "ad_platform"
    const val PLACE_ID = "place_id"
    const val PERIOD_ID = "period_id"
    const val LEAVE_DAYS = "leave_days"
    const val PHOTO_INDEX = "photo_index"
    const val SHARE_TYPE = "share_type"
    const val RECOMMENDATION_PERIOD_KEY = "recommendation_period_key"
    const val EXPERIENCE_ID = "experience_id"
    const val SCREEN = "screen"
    const val ENTRY_TYPE = "entry_type"
}
