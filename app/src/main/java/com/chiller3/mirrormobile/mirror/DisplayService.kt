/*
 * SPDX-FileCopyrightText: 2024-2026 Andrew Gunnerson
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.chiller3.mirrormobile.mirror

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator

/**
 * Android Auto navigation-category template entry point.
 *
 * This follows the pattern used by maxteneff/aabrowser-drive and xrvnsp/Love-Drive: a
 * [CarAppService] declared as `androidx.car.app.category.NAVIGATION` that draws on the raw surface
 * delivered to a [androidx.car.app.navigation.model.NavigationTemplate]. Android Auto keeps that
 * surface available while the vehicle is moving, unlike a parked activity (`CAR_LAUNCHER`), which
 * the host covers as soon as the car starts moving.
 */
class DisplayService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = DisplayScreen(carContext)
    }
}
