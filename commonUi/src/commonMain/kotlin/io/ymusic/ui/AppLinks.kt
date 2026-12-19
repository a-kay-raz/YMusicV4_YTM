package io.ymusic.ui

import io.ymusic.remoteconfig.RemoteConfigData

/** The app's links: the remote config's value when it sends one, else the built-in one. */
internal class AppLinks(config: RemoteConfigData?) {
    val website: String = config?.features?.websiteUrl ?: "https://ymusic.io"
    /** This fork's releases page: the release notes there are the changelog. */
    val changelog: String = "https://github.com/a-kay-raz/YMusicV4_YTM/releases"
}
