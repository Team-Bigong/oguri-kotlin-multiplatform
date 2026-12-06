package com.bigong.oguri.data.remote

import com.bigong.oguri.data.remote.model.request.DeleteMyPageSavedPlaceRequest
import com.bigong.oguri.data.remote.model.request.DeleteMyPageSelectedPeriodRequest
import com.bigong.oguri.data.remote.model.request.UpdateMyPageProfileRequest
import com.bigong.oguri.data.remote.model.response.MyPageProfileResponse
import com.bigong.oguri.data.remote.model.response.MyPageResponse

interface MyPageRemoteDataSource {
    suspend fun getMyPageResponse(): MyPageResponse

    suspend fun updateProfile(request: UpdateMyPageProfileRequest): MyPageProfileResponse

    suspend fun deleteSelectedPeriod(request: DeleteMyPageSelectedPeriodRequest): MyPageResponse

    suspend fun deleteSavedPlace(request: DeleteMyPageSavedPlaceRequest): MyPageResponse

    suspend fun withdraw()
}
