package com.bigong.oguri.domain.usecase

import com.bigong.oguri.domain.model.MyPageProfileUpdate
import com.bigong.oguri.domain.model.MyPageProfileUpdateResult
import com.bigong.oguri.domain.repository.MyPageRepository
import dev.zacsweers.metro.Inject

@Inject
class UpdateMyPageProfileUseCase(
    private val myPageRepository: MyPageRepository,
) {
    suspend operator fun invoke(update: MyPageProfileUpdate): MyPageProfileUpdateResult = myPageRepository.updateProfile(update)
}
