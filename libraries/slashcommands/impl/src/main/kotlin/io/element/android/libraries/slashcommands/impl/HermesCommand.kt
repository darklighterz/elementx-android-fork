/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.slashcommands.impl

import androidx.annotation.StringRes

/**
 * Commands understood by the Hermes gateway when they arrive as a message in the bot's room.
 *
 * They are **not** executed locally: the composer sends them verbatim (see `CommandParser`) and the
 * bot answers. They are offered in the composer's slash-command autocomplete next to the local ones
 * so the command set is discoverable, with a "Hermes" prefix on the description to say who acts on
 * them.
 */
enum class HermesCommand(
    val command: String,
    val parameters: String? = null,
    @StringRes val description: Int,
) {
    NEW(command = "/new", description = R.string.slash_command_hermes_new),
    STOP(command = "/stop", description = R.string.slash_command_hermes_stop),
    MODEL(command = "/model", parameters = "[name]", description = R.string.slash_command_hermes_model),
    STATUS(command = "/status", description = R.string.slash_command_hermes_status),
    APPROVE(command = "/approve", description = R.string.slash_command_hermes_approve),
    DENY(command = "/deny", description = R.string.slash_command_hermes_deny),
    AGENTS(command = "/agents", description = R.string.slash_command_hermes_agents),
    GOAL(command = "/goal", parameters = "[text]", description = R.string.slash_command_hermes_goal),
    CRON(command = "/cron", parameters = "[sub]", description = R.string.slash_command_hermes_cron),
    SKILLS(command = "/skills", parameters = "[query]", description = R.string.slash_command_hermes_skills),
    USAGE(command = "/usage", description = R.string.slash_command_hermes_usage),
    HELP(command = "/help", description = R.string.slash_command_hermes_help),
    SETHOME(command = "/sethome", description = R.string.slash_command_hermes_sethome),
    ;

    /** True when *input* names this command (the leading slash and case are ignored). */
    fun matches(input: CharSequence): Boolean =
        input.length == command.length && command.contentEquals(input, ignoreCase = true)

    companion object {
        /** The command *input* names, or null when it is not one the bot handles. */
        fun find(input: CharSequence): HermesCommand? = entries.firstOrNull { it.matches(input) }

        /**
         * Commands whose name starts with what has been typed, for the autocomplete list. *input*
         * is the text after the slash, the same shape [Command.startsWith] receives.
         */
        fun suggestionsFor(input: CharSequence): List<HermesCommand> =
            entries.filter { it.command.removePrefix("/").startsWith(input.toString(), ignoreCase = true) }
    }
}
