package com.example.network

import com.squareup.moshi.Moshi
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.UUID
import java.util.concurrent.TimeUnit

object ApiClient {

    private val moshi: Moshi = Moshi.Builder().build()

    fun create(baseUrl: String, tokenProvider: () -> String): AgentApi? {
        val sanitized = baseUrl.trim().trimEnd('/')
        if (sanitized.isBlank() || !sanitized.startsWith("https://", ignoreCase = true)) {
            return null
        }

        val authAndRequestIdInterceptor = Interceptor { chain ->
            val requestBuilder = chain.request().newBuilder()
                .header("X-Request-ID", UUID.randomUUID().toString())
                .header("Accept", "application/json")
            val token = tokenProvider()
            if (token.isNotBlank()) {
                requestBuilder.header("Authorization", "Bearer $token")
            }
            chain.proceed(requestBuilder.build())
        }

        val okHttp = OkHttpClient.Builder()
            .addInterceptor(authAndRequestIdInterceptor)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl("$sanitized/")
            .client(okHttp)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(AgentApi::class.java)
    }
}
