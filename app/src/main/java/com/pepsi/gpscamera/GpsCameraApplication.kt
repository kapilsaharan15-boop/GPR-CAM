package com.pepsi.gpscamera

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * Application entry point. @HiltAndroidApp triggers Hilt's code generation,
 * creating the base component that every other Hilt-annotated class in the
 * app (ViewModels, Activities, Fragments) hangs off of.
 */
@HiltAndroidApp
class GpsCameraApplication : Application()
