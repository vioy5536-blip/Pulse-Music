package com.pulse.music.data.soundcloud

import com.pulse.music.data.generate.GeneratedTrack
import com.pulse.music.data.generate.soundCloudTrackIdOrNull
import com.pulse.music.data.generate.youtubeVideoIdOrNull
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SoundCloudTrackIdentityTest {
    @Test
    fun keepsProviderIdOutOfYouTubeAndLocalFields() {
        val track = SoundCloudTrack(id = 91827364L, title = "Song", artist = "Artist")
            .toGeneratedTrack()
        assertThat(track.soundCloudTrackIdOrNull()).isEqualTo("91827364")
        assertThat(track.youtubeVideoIdOrNull()).isNull()
    }

    @Test
    fun rejectsNonSoundCloudUrls() {
        assertThat(GeneratedTrack(name = "a", artist = "b", url = "dQw4w9WgXcQ").soundCloudTrackIdOrNull()).isNull()
        assertThat(
            GeneratedTrack(name = "a", artist = "b", url = "/music/file.mp3").soundCloudTrackIdOrNull(),
        ).isNull()
    }
}
