// v2026.12.31
package art.kquinn.kuetv

/**
 * Every part of KueTV the screens watch for changes, woken before the first screen is drawn.
 *
 * Such a part wakes the first time anything uses it. When that was work out of sight, at the very moment the first
 * screen was being drawn, the screen met something newer than itself and KueTV stopped. Awake first, it can't happen.
 */
internal object Wake {
    /** Kept, so none of them is passed over as unused. */
    @Volatile
    var awake: List<Any> = emptyList()
        private set

    /** On the screen's thread, before anything is drawn. */
    fun all() {
        if (awake.isNotEmpty()) return
        awake =
            listOf(
                AddOnChannels,
                AddOnStore,
                Aerial,
                AerialLists,
                AppOrder,
                AutoSubs,
                Backup,
                ChannelOrder,
                Choices,
                CloudRecorder,
                Combined,
                Exit,
                FavouritePeople,
                Folds,
                FreeGuides,
                FreeStore,
                Health,
                HiddenChannels,
                History,
                HomePresses,
                KuePanels,
                LastLive,
                Listing,
                LoadStep,
                Looks,
                MyCategories,
                NetWatch,
                Opening,
                PhoneLink,
                PhoneShare,
                Pip,
                PlayerApps,
                PlutoChannels,
                Positions,
                Profiles,
                Providers,
                Recent,
                Recordings,
                Reminders,
                Remote,
                RemotePage,
                Renames,
                Resumes,
                RteCatchUp,
                Screen,
                ScreenReader,
                SearchHistory,
                SeriesLinks,
                Share,
                SharedMini,
                SleepTimer,
                SpareKeys,
                Sync,
                TimedStore,
                Towns,
                Trending,
                TvHome,
                TvRemote,
                UiLang,
                Updates,
                VoiceListen,
                VoiceSearch,
                Vpn,
                Watched,
                Weather,
                Wishes,
            )
    }
}
