package com.bigong.oguri.core.di

import com.bigong.oguri.core.deeplink.DeepLinkStore
import com.bigong.oguri.core.deeplink.provideDeepLinkStore
import com.bigong.oguri.data.local.RecentSearchKeywordLocalDataSource
import com.bigong.oguri.data.remote.AuthRemoteDataSource
import com.bigong.oguri.data.remote.CalendarRemoteDataSource
import com.bigong.oguri.data.remote.HomeRemoteDataSource
import com.bigong.oguri.data.remote.KtorAuthRemoteDataSource
import com.bigong.oguri.data.remote.KtorCalendarRemoteDataSource
import com.bigong.oguri.data.remote.KtorHomeRemoteDataSource
import com.bigong.oguri.data.remote.KtorMyPageRemoteDataSource
import com.bigong.oguri.data.remote.KtorPlaceDetailRemoteDataSource
import com.bigong.oguri.data.remote.KtorSearchRemoteDataSource
import com.bigong.oguri.data.remote.MyPageRemoteDataSource
import com.bigong.oguri.data.remote.PlaceDetailRemoteDataSource
import com.bigong.oguri.data.remote.SearchRemoteDataSource
import com.bigong.oguri.data.repository.DefaultAuthRepository
import com.bigong.oguri.data.repository.DefaultCalendarRepository
import com.bigong.oguri.data.repository.DefaultHomeRepository
import com.bigong.oguri.data.repository.DefaultMyPageRepository
import com.bigong.oguri.data.repository.DefaultPlaceDetailRepository
import com.bigong.oguri.data.repository.DefaultSearchRepository
import com.bigong.oguri.data.repository.DefaultTravelLedgerRepository
import com.bigong.oguri.data.repository.DefaultTravelPlanRepository
import com.bigong.oguri.data.repository.DefaultTravelRecommendationUsageRepository
import com.bigong.oguri.data.repository.DefaultTravelRecoveryRepository
import com.bigong.oguri.data.repository.DefaultTravelReminderRepository
import com.bigong.oguri.domain.repository.AuthRepository
import com.bigong.oguri.domain.repository.CalendarRepository
import com.bigong.oguri.domain.repository.HomeRepository
import com.bigong.oguri.domain.repository.MyPageRepository
import com.bigong.oguri.domain.repository.PlaceDetailRepository
import com.bigong.oguri.domain.repository.SearchRepository
import com.bigong.oguri.domain.repository.TravelCollaborationRepository
import com.bigong.oguri.domain.repository.TravelLedgerRepository
import com.bigong.oguri.domain.repository.TravelPlaceRepository
import com.bigong.oguri.domain.repository.TravelPlanRepository
import com.bigong.oguri.domain.repository.TravelRecommendationUsageRepository
import com.bigong.oguri.domain.repository.TravelRecoveryRepository
import com.bigong.oguri.domain.repository.TravelReminderRepository
import com.bigong.oguri.feature.calendar.ui.CalendarViewModel
import com.bigong.oguri.feature.home.ui.HomeViewModel
import com.bigong.oguri.feature.login.ui.LoginViewModel
import com.bigong.oguri.feature.mypage.ui.MyPageViewModel
import com.bigong.oguri.feature.onboarding.ui.OnboardingViewModel
import com.bigong.oguri.feature.perioddetail.ui.PeriodDetailViewModel
import com.bigong.oguri.feature.placedetail.ui.PlaceDetailViewModel
import com.bigong.oguri.feature.search.ui.SearchViewModel
import com.bigong.oguri.feature.splash.ui.SplashViewModel
import com.bigong.oguri.feature.travelplanner.ui.TravelCollaborationViewModel
import com.bigong.oguri.feature.travelplanner.ui.TravelPlannerViewModel
import com.bigong.oguri.feature.travelplanner.ui.ledger.TravelLedgerViewModel
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provider
import dev.zacsweers.metro.Provides
import io.ktor.client.HttpClient
import com.bigong.oguri.data.local.provideRecentSearchKeywordLocalDataSource as createRecentSearchKeywordLocalDataSource

@DependencyGraph
internal interface AppGraph {
    val deepLinkStore: DeepLinkStore
    val calendarViewModelProvider: Provider<CalendarViewModel>
    val homeViewModelProvider: Provider<HomeViewModel>
    val loginViewModelProvider: Provider<LoginViewModel>
    val myPageViewModelProvider: Provider<MyPageViewModel>
    val onboardingViewModelProvider: Provider<OnboardingViewModel>
    val periodDetailViewModelProvider: Provider<PeriodDetailViewModel>
    val placeDetailViewModelProvider: Provider<PlaceDetailViewModel>
    val searchViewModelProvider: Provider<SearchViewModel>
    val splashViewModelProvider: Provider<SplashViewModel>
    val travelCollaborationViewModelProvider: Provider<TravelCollaborationViewModel>
    val travelLedgerViewModelProvider: Provider<TravelLedgerViewModel>
    val travelPlannerViewModelProvider: Provider<TravelPlannerViewModel>
    val travelRecommendationUsage: TravelRecommendationUsageRepository

    @Provides
    fun provideAuthRemoteDataSource(implementation: KtorAuthRemoteDataSource): AuthRemoteDataSource = implementation

    @Provides
    fun provideCalendarRemoteDataSource(implementation: KtorCalendarRemoteDataSource): CalendarRemoteDataSource = implementation

    @Provides
    fun provideHomeRemoteDataSource(implementation: KtorHomeRemoteDataSource): HomeRemoteDataSource = implementation

    @Provides
    fun provideMyPageRemoteDataSource(implementation: KtorMyPageRemoteDataSource): MyPageRemoteDataSource = implementation

    @Provides
    fun providePlaceDetailRemoteDataSource(implementation: KtorPlaceDetailRemoteDataSource): PlaceDetailRemoteDataSource = implementation

    @Provides
    fun provideSearchRemoteDataSource(implementation: KtorSearchRemoteDataSource): SearchRemoteDataSource = implementation

    @Provides
    fun provideRecentSearchKeywordLocalDataSource(): RecentSearchKeywordLocalDataSource = createRecentSearchKeywordLocalDataSource()

    @Provides
    fun provideAuthRepository(implementation: DefaultAuthRepository): AuthRepository = implementation

    @Provides
    fun provideCalendarRepository(implementation: DefaultCalendarRepository): CalendarRepository = implementation

    @Provides
    fun provideHomeRepository(implementation: DefaultHomeRepository): HomeRepository = implementation

    @Provides
    fun provideMyPageRepository(implementation: DefaultMyPageRepository): MyPageRepository = implementation

    @Provides
    fun providePlaceDetailRepository(implementation: DefaultPlaceDetailRepository): PlaceDetailRepository = implementation

    @Provides
    fun provideSearchRepository(implementation: DefaultSearchRepository): SearchRepository = implementation

    @Provides
    fun provideTravelLedgerRepository(implementation: DefaultTravelLedgerRepository): TravelLedgerRepository = implementation

    @Provides
    fun provideTravelPlanRepository(implementation: DefaultTravelPlanRepository): TravelPlanRepository = implementation

    @Provides
    fun provideTravelPlaceRepository(implementation: DefaultTravelPlanRepository): TravelPlaceRepository = implementation

    @Provides
    fun provideTravelCollaborationRepository(implementation: DefaultTravelPlanRepository): TravelCollaborationRepository = implementation

    @Provides
    fun provideTravelReminderRepository(implementation: DefaultTravelReminderRepository): TravelReminderRepository = implementation

    @Provides
    fun provideTravelRecommendationUsage(implementation: DefaultTravelRecommendationUsageRepository): TravelRecommendationUsageRepository =
        implementation

    @Provides
    fun provideTravelRecoveryRepository(implementation: DefaultTravelRecoveryRepository): TravelRecoveryRepository = implementation

    @Provides
    fun provideDeepLinkStoreInstance(): DeepLinkStore = provideDeepLinkStore()

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(
            @Provides httpClient: HttpClient,
        ): AppGraph
    }
}
