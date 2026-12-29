package com.codeframe78.twentyfourseven.player.ui

import com.codeframe78.twentyfourseven.player.domain.MemberProfileStatus
import com.codeframe78.twentyfourseven.player.domain.MemberProfileState
import com.codeframe78.twentyfourseven.player.domain.MemberProfile
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import com.codeframe78.twentyfourseven.player.domain.EditableProfile
import com.codeframe78.twentyfourseven.player.domain.PrivateMessageCompose
import com.codeframe78.twentyfourseven.player.domain.PrivateMessageComposeStatus
import com.codeframe78.twentyfourseven.player.domain.ProfileEditForm
import com.codeframe78.twentyfourseven.player.domain.ProfileEditState
import com.codeframe78.twentyfourseven.player.domain.ProfileEditStatus
import com.codeframe78.twentyfourseven.player.domain.Station
import com.codeframe78.twentyfourseven.player.domain.StationExtrasState
import com.codeframe78.twentyfourseven.player.domain.StationId
import org.junit.Rule
import org.junit.Test

class CommunityDraftsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val station = Station(
        id = StationId("sst"),
        name = "StreamingSoundtracks.com",
        shortName = "SST",
        description = "Live radio",
        websiteUrl = "https://streamingsoundtracks.com/",
    )

    @Test
    fun aMessageDraftSurvivesTheScreenBeingRebuiltAndStaysReadableWhenNotSent() {
        var compose by mutableStateOf(PrivateMessageCompose(PrivateMessageComposeStatus.Ready, "Listener"))
        val actions = PrivateMessageActions(
            onDraftChange = { subject, body, reviewing ->
                compose = compose.copy(subject = subject, body = body, reviewing = reviewing)
            },
        )
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { MaterialTheme { PrivateMessageComposeDialog(compose, actions) } }
        composeRule.onNodeWithTag("private_message_subject").performTextInput("Hello")
        composeRule.onNodeWithTag("private_message_text").performTextInput("A long note")

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Hello").assertIsDisplayed()
        composeRule.onNodeWithText("A long note").assertIsDisplayed()

        composeRule.runOnIdle { compose = compose.copy(status = PrivateMessageComposeStatus.Unconfirmed) }

        composeRule.onNodeWithText("A long note").assertIsDisplayed()
    }

    @Test
    fun profileEditsSurviveTheScreenBeingRebuilt() {
        val form = ProfileEditForm("/modules.php?name=Your_Account", emptyList(), EditableProfile(), emptyList())
        var edit by mutableStateOf(ProfileEditState(ProfileEditStatus.Ready, form))
        val actions = StationExtrasActions(onProfileDraftChange = { edit = edit.copy(draft = it) })
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            MaterialTheme {
                ProfileEditDialog(
                    MainUiState(
                        stations = listOf(station),
                        selectedStation = station,
                        extras = StationExtrasState(station.id, profileEdit = edit),
                    ),
                    actions,
                )
            }
        }
        composeRule.onNodeWithTag("profile_edit_real_name").performTextInput("Pat Listener")

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Pat Listener").assertIsDisplayed()
    }

    @Test
    fun theAnswerToSavingAProfileShowsWhileTheSaveButtonIsInView() {
        val form = ProfileEditForm("/modules.php?name=Your_Account", emptyList(), EditableProfile(), emptyList())
        var edit by mutableStateOf(ProfileEditState(ProfileEditStatus.Ready, form))
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                MaterialTheme {
                    ProfileEditDialog(
                        MainUiState(
                            stations = listOf(station),
                            selectedStation = station,
                            extras = StationExtrasState(station.id, profileEdit = edit),
                        ),
                        StationExtrasActions(),
                    )
                }
            }
        }
        composeRule.onNodeWithTag("profile_edit_save").performScrollTo().assertIsDisplayed()

        composeRule.runOnIdle {
            edit = edit.copy(status = ProfileEditStatus.Saved, message = "Your profile was saved.")
        }
        composeRule.onNodeWithTag("profile_edit_message").assertIsDisplayed()

        composeRule.runOnIdle {
            edit = edit.copy(status = ProfileEditStatus.Ready, message = "Saving did not work.")
        }
        composeRule.onNodeWithText("Saving did not work.").assertIsDisplayed()
    }

    @Test
    fun theFavoritesButtonOnAFullProfileCardCanBeScrolledTo() {
        val profile = MemberProfile(
            "Listener", "Apr 20, 2002", "Springfield", "Captain", "VIP", isOnline = true, avatarUrl = null,
            badges = List(12) { "Badge number $it" }, memberNumber = "101", publicFavoritesBadge = "Public Favorites",
            forumPosts = 40,
        )
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                MaterialTheme {
                    MemberProfileDialog(
                        MainUiState(
                            stations = listOf(station),
                            selectedStation = station,
                            extras = StationExtrasState(
                                station.id,
                                profile = MemberProfileState(MemberProfileStatus.Ready, "Listener", profile),
                            ),
                        ),
                        StationExtrasActions(),
                        onSendMessage = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("member_profile_favorites").performScrollTo().assertIsDisplayed()
    }
}

