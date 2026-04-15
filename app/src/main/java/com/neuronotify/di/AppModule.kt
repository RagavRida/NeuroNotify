package com.neuronotify.di

import android.content.Context
import com.google.android.gms.location.ActivityRecognitionClient
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.ActivityRecognition

import com.google.android.gms.location.LocationServices
import com.neuronotify.agents.AgentOrchestrator
import com.neuronotify.ai.AIDecisionEngine
import com.neuronotify.ai.inference.CloudLLMInference
import com.neuronotify.ai.inference.LLMInference
import com.neuronotify.ai.tone.ToneEngine
import com.neuronotify.context.ContextEngine
import com.neuronotify.context.providers.*
import com.neuronotify.data.local.BehaviorDao
import com.neuronotify.data.local.NotificationDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideFusedLocationClient(@ApplicationContext context: Context): FusedLocationProviderClient {
        return LocationServices.getFusedLocationProviderClient(context)
    }

    @Provides
    @Singleton
    fun provideActivityRecognitionClient(@ApplicationContext context: Context): ActivityRecognitionClient {
        return ActivityRecognition.getClient(context)
    }

    @Provides
    @Singleton
    fun provideTimeCalendarProvider(@ApplicationContext context: Context): TimeCalendarProvider {
        return TimeCalendarProvider(context)
    }

    @Provides
    @Singleton
    fun provideDeviceStateProvider(@ApplicationContext context: Context): DeviceStateProvider {
        return DeviceStateProvider(context)
    }

    @Provides
    @Singleton
    fun provideLocationProvider(
        @ApplicationContext context: Context,
        fusedLocationClient: FusedLocationProviderClient
    ): LocationProvider {
        return LocationProvider(context, fusedLocationClient)
    }

    @Provides
    @Singleton
    fun provideMotionProvider(
        @ApplicationContext context: Context,
        activityRecognitionClient: ActivityRecognitionClient
    ): MotionProvider {
        return MotionProvider(context, activityRecognitionClient)
    }

    // --- New Contextual Personality Providers ---

    @Provides
    @Singleton
    fun provideSeasonProvider(): SeasonProvider {
        return SeasonProvider()
    }

    @Provides
    @Singleton
    fun provideFestivalProvider(): FestivalProvider {
        return FestivalProvider()
    }

    @Provides
    @Singleton
    fun provideWeatherProvider(): WeatherProvider {
        val provider = WeatherProvider()
        // API key will be configured from UserPreferences at runtime
        // via ContextEngine or SettingsViewModel
        val weatherKey = com.neuronotify.BuildConfig.WEATHER_API_KEY
        if (weatherKey.isNotBlank()) {
            provider.setApiKey(weatherKey)
        }
        return provider
    }

    @Provides
    @Singleton
    fun provideMoodProvider(
        behaviorDao: BehaviorDao,
        notificationDao: NotificationDao
    ): MoodProvider {
        return MoodProvider(behaviorDao, notificationDao)
    }

    @Provides
    @Singleton
    fun provideTrendingProvider(): TrendingProvider {
        val provider = TrendingProvider()
        val newsKey = com.neuronotify.BuildConfig.NEWS_API_KEY
        if (newsKey.isNotBlank()) {
            provider.setApiKey(newsKey)
        }
        return provider
    }

    // --- Tone Engine ---

    @Provides
    @Singleton
    fun provideToneEngine(): ToneEngine {
        return ToneEngine()
    }

    // --- Context Engine (now with all providers) ---

    @Provides
    @Singleton
    fun provideContextEngine(
        timeCalendarProvider: TimeCalendarProvider,
        deviceStateProvider: DeviceStateProvider,
        locationProvider: LocationProvider,
        motionProvider: MotionProvider,
        seasonProvider: SeasonProvider,
        festivalProvider: FestivalProvider,
        weatherProvider: WeatherProvider,
        moodProvider: MoodProvider,
        trendingProvider: TrendingProvider
    ): ContextEngine {
        return ContextEngine(
            timeCalendarProvider,
            deviceStateProvider,
            locationProvider,
            motionProvider,
            seasonProvider,
            festivalProvider,
            weatherProvider,
            moodProvider,
            trendingProvider
        )
    }

    // --- Agent Orchestrator ---

    @Provides
    @Singleton
    fun provideAgentOrchestrator(@ApplicationContext context: Context): AgentOrchestrator {
        return AgentOrchestrator(context)
    }

    @Provides
    @Singleton
    fun provideLLMInference(@ApplicationContext context: Context): LLMInference {
        val inference = CloudLLMInference(context)

        // Auto-configuration from BuildConfig
        // We prioritize Gemini as a cost-effective default, fallback to Groq
        val geminiKey = com.neuronotify.BuildConfig.GEMINI_API_KEY
        val groqKey = com.neuronotify.BuildConfig.GROQ_API_KEY

        if (geminiKey.isNotBlank()) {
            android.util.Log.d("AppModule", "Configuring Gemini with key length: ${geminiKey.length}")
            inference.configure(
                com.neuronotify.ai.inference.ProviderConfig(
                    provider = com.neuronotify.ai.inference.LLMProvider.GEMINI,
                    apiKey = geminiKey
                )
            )
        } else if (groqKey.isNotBlank()) {
            android.util.Log.d("AppModule", "Configuring Groq with key length: ${groqKey.length}")
            inference.configure(
                com.neuronotify.ai.inference.ProviderConfig(
                    provider = com.neuronotify.ai.inference.LLMProvider.GROQ,
                    apiKey = groqKey
                )
            )
        } else {
            android.util.Log.e("AppModule", "CRITICAL: No API keys found in BuildConfig. AI features will be unavailable.")
        }

        return inference
    }
}
