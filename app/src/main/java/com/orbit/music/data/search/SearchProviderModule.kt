package com.orbit.music.data.search

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SearchProviderModule {
    @Binds
    @IntoSet
    @Singleton
    abstract fun bindYouTubeMusicProvider(provider: YouTubeMusicProvider): MusicProvider

    @Binds
    @IntoSet
    @Singleton
    abstract fun bindSoundCloudProvider(provider: SoundCloudProvider): MusicProvider

    @Binds
    @IntoSet
    @Singleton
    abstract fun bindSpotifyProvider(provider: SpotifyProvider): MusicProvider
}
