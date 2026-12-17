package com.lostf1sh.pixelplayeross.data.preferences

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class SongTapActionTest {

    @Test
    fun `storage keys round trip`() {
        SongTapAction.entries.forEach { action ->
            assertThat(SongTapAction.fromStorageKey(action.storageKey)).isEqualTo(action)
        }
    }

    @Test
    fun `missing or unknown storage key falls back to playing now`() {
        assertThat(SongTapAction.DEFAULT).isEqualTo(SongTapAction.PLAY_NOW)
        assertThat(SongTapAction.fromStorageKey(null)).isEqualTo(SongTapAction.PLAY_NOW)
        assertThat(SongTapAction.fromStorageKey("")).isEqualTo(SongTapAction.PLAY_NOW)
        assertThat(SongTapAction.fromStorageKey("shuffle")).isEqualTo(SongTapAction.PLAY_NOW)
    }

    @Test
    fun `storage keys are stable`() {
        assertThat(SongTapAction.PLAY_NOW.storageKey).isEqualTo("play_now")
        assertThat(SongTapAction.PLAY_NEXT.storageKey).isEqualTo("play_next")
        assertThat(SongTapAction.ADD_TO_QUEUE.storageKey).isEqualTo("add_to_queue")
        assertThat(SongTapAction.ASK.storageKey).isEqualTo("ask")
    }
}
