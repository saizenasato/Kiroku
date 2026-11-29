package io.chibi.bridge.sdk

import androidx.core.content.FileProvider

/**
 * Dedicated [FileProvider] used to hand a downloaded runtime host APK to the
 * package installer. A separate class is required because manifest merging keys
 * providers by class name: declaring `androidx.core.content.FileProvider` here
 * would collide with the host app's own provider.
 */
class ChibiHostFileProvider : FileProvider()
