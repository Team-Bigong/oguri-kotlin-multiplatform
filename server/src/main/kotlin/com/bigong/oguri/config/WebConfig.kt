package com.bigong.oguri.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.CorsRegistry
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration
class WebConfig(
    private val authInterceptor: AuthInterceptor,
    private val adminAuthInterceptor: AdminAuthInterceptor,
    private val travelOperationInterceptor: TravelOperationInterceptor,
    @param:Value("\${admin.auth-allowed-origins:https://www.oguri.kr,https://oguri.kr}")
    private val adminAuthAllowedOrigins: List<String>,
) : WebMvcConfigurer {
    override fun addCorsMappings(registry: CorsRegistry) {
        registry
            .addMapping("/api/admin/v1/auth/**")
            .allowedOrigins(*adminAuthAllowedOrigins.toTypedArray())
            .allowedMethods("POST")
            .allowedHeaders("Content-Type", "Authorization")
            .allowCredentials(true)
            .maxAge(3600)

        registry
            .addMapping("/**") // 모든 경로에 대해
            .allowedOrigins("*") // 모든 도메인 허용
            .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS") // 허용할 HTTP 메서드
            .allowedHeaders("*") // 모든 헤더 허용
            .maxAge(3600) // 캐시 시간 (1시간)
    }

    override fun addInterceptors(registry: InterceptorRegistry) {
        registry
            .addInterceptor(adminAuthInterceptor)
            .addPathPatterns("/api/admin/**")

        registry
            .addInterceptor(authInterceptor)
            .addPathPatterns("/api/**")
            .excludePathPatterns(
                "/api/admin/**",
                "/api/v1/auth/login/kakao",
                "/api/v1/auth/login/apple",
                "/api/v1/auth/refresh",
            )
        registry.addInterceptor(travelOperationInterceptor).addPathPatterns("/api/v1/**")
    }
}
