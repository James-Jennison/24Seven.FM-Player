package com.codeframe78.twentyfourseven.player.data

import com.codeframe78.twentyfourseven.player.domain.CalendarDay
import com.codeframe78.twentyfourseven.player.domain.EditableProfile
import com.codeframe78.twentyfourseven.player.domain.MemberListSort
import com.codeframe78.twentyfourseven.player.domain.MemberProfile
import com.codeframe78.twentyfourseven.player.domain.OnlineMember
import com.codeframe78.twentyfourseven.player.domain.PLAYED_HISTORY_BLOCK_HOURS
import com.codeframe78.twentyfourseven.player.domain.PlayedHistoryEntry
import com.codeframe78.twentyfourseven.player.domain.ProfileEditForm
import com.codeframe78.twentyfourseven.player.domain.RecentlyAddedBatch
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.StationNewsStory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.LocalDate

internal interface ExtrasRemoteDataSource {
    /** The member's public profile card, or null when the station knows no such member. */
    suspend fun profile(stationId: StationId, username: String): MemberProfile?

    /** The public favorites list of the member with this number. Needs the listener's own station session. */
    suspend fun memberFavorites(stationId: StationId, memberNumber: String, page: Int = 1): FavoriteTracksPage
    suspend fun history(stationId: StationId, date: LocalDate, startHour: Int): List<PlayedHistoryEntry>
    suspend fun news(stationId: StationId): List<StationNewsStory>
    suspend fun recentlyAdded(stationId: StationId): List<RecentlyAddedBatch>
    suspend fun albumReviews(stationId: StationId, albumId: String): AlbumReviewsPage
    suspend fun onlineNow(stationId: StationId): OnlineBlock
    suspend fun members(stationId: StationId, query: String, sort: MemberListSort, start: Int): MembersPage
    suspend fun calendar(stationId: StationId): List<CalendarDay>

    /** The member's own Edit Profile form. Needs the listener's own station session. */
    suspend fun profileEditForm(stationId: StationId): ProfileEditForm

    /** Posts the whole form back with the edited fields, then reads it again. Returns the form as the station kept it. */
    suspend fun saveProfile(stationId: StationId, form: ProfileEditForm, edited: EditableProfile): ProfileEditForm
}

/** The station offered no form to a page that needs one; the response was not a sign-in page either. */
internal class StationFormUnavailableException : IOException("Station form was not offered")

/** The station answered with a server error or an empty page, as opposed to the device being offline. */
internal fun Throwable.isStationSideFailure(): Boolean =
    (this is StationHttpException && status >= 500) || this is StationFormUnavailableException

/** Reads station information with plain GET requests. Nothing here changes anything on the station. */
internal class StationExtrasRemoteDataSource(
    private val pages: StationPages,
    private val parser: StationExtrasParser = StationExtrasParser(),
    private val favoritesParser: FavoriteTracksPageParser = FavoriteTracksPageParser(),
    private val catalogParser: StationCatalogParser = StationCatalogParser(),
    private val communityParser: StationCommunityParser = StationCommunityParser(),
    private val sessionEvidence: AuthLoginResultParser = AuthLoginResultParser(),
) : ExtrasRemoteDataSource {
    override suspend fun profile(stationId: StationId, username: String): MemberProfile? =
        withContext(Dispatchers.IO) {
            val name = username.trim()
            require(name.isNotEmpty() && name.length <= MAX_NAME_CHARACTERS)
            val response = try {
                pages.get(stationId, PROFILE_PATH + encode(name), PROFILE_LIMIT)
            } catch (failure: StationHttpException) {
                // The station answers an unknown member with 404.
                if (failure.status == HTTP_NOT_FOUND) return@withContext null
                throw failure
            }
            parser.parseProfile(response.body, pages.origin(stationId))
                ?.takeIf { it.username.equals(name, ignoreCase = true) }
        }

    override suspend fun memberFavorites(stationId: StationId, memberNumber: String, page: Int): FavoriteTracksPage =
        withContext(Dispatchers.IO) {
            require(memberNumber.matches(MEMBER_NUMBER))
            require(page >= 1)
            // The stations show a favorites list to signed-in members only.
            if (!pages.hasSession(stationId)) throw FavoritesAuthenticationRequiredException()
            val origin = pages.origin(stationId)
            val discovery = pages.get(stationId, MEMBER_FAVORITES_PATH + memberNumber, FAVORITES_PAGE_LIMIT)
            val listUrl = try {
                favoritesParser.parseListUrl(discovery.body, origin)
            } catch (failure: FavoritesAuthenticationRequiredException) {
                pages.expireSession(stationId)
                throw failure
            }
            // The station must point at the list of the member that was asked for, never at somebody else's.
            if (favoritesParser.listMemberNumber(listUrl) != memberNumber) {
                throw IOException("Favorites list belongs to a different member")
            }
            val list = URI(listPageUrl(listUrl, page, requestableOnly = false))
            val response = pages.get(stationId, "${list.rawPath}?${list.rawQuery}", FAVORITES_LIST_LIMIT)
            if (favoritesParser.showsSignedOutVisitor(response.body, origin)) {
                pages.expireSession(stationId)
                throw FavoritesAuthenticationRequiredException()
            }
            favoritesParser.parseTracksPage(response.body, origin)
        }

    override suspend fun history(stationId: StationId, date: LocalDate, startHour: Int): List<PlayedHistoryEntry> =
        withContext(Dispatchers.IO) {
            require(startHour in 0..(24 - PLAYED_HISTORY_BLOCK_HOURS))
            // The station returns the hour before and the hour after the requested time.
            val middle = "%02d:00:00".format(startHour + 1)
            val response = pages.get(stationId, "$HISTORY_PATH?histdate=$date&histtime=$middle", HISTORY_LIMIT)
            parser.parseHistory(response.body, pages.origin(stationId))
        }

    override suspend fun news(stationId: StationId): List<StationNewsStory> = withContext(Dispatchers.IO) {
        parser.parseNews(pages.get(stationId, NEWS_PATH, NEWS_LIMIT).body, pages.origin(stationId))
    }

    override suspend fun recentlyAdded(stationId: StationId): List<RecentlyAddedBatch> = withContext(Dispatchers.IO) {
        catalogParser.parseRecentlyAdded(pages.get(stationId, RECENTLY_ADDED_PATH, NEWS_LIMIT).body, pages.origin(stationId))
    }

    override suspend fun albumReviews(stationId: StationId, albumId: String): AlbumReviewsPage =
        withContext(Dispatchers.IO) {
            require(albumId.matches(ALBUM_ID))
            catalogParser.parseAlbumReviews(
                pages.get(stationId, ALBUM_PATH + encode(albumId), ALBUM_LIMIT).body,
                pages.origin(stationId),
            )
        }

    override suspend fun onlineNow(stationId: StationId): OnlineBlock = withContext(Dispatchers.IO) {
        val block = communityParser.parseOnlineBlock(
            pages.get(stationId, HOME_PATH, HOME_LIMIT).body,
            pages.origin(stationId),
        )
        var lookups = 0
        var unanswered = 0
        block.copy(
            members = block.members.map { member ->
                if (!member.isNameTruncated || member.memberNumber == null || unanswered >= MAX_UNANSWERED_LOOKUPS ||
                    lookups++ >= MAX_NAME_LOOKUPS
                ) {
                    member
                } else {
                    // A caller that has gone away asks the station for nothing more.
                    ensureActive()
                    try {
                        withFullName(stationId, member)
                    } catch (failure: IOException) {
                        // A card the station refuses is that member's alone. A station that is not answering would
                        // hold the member list for a timeout per name.
                        if (failure !is StationHttpException || failure.status >= 500) unanswered++
                        member
                    }
                }
            },
        )
    }

    /** The member with the full name their public profile card gives, or as they were when the card does not give it. */
    private fun withFullName(stationId: StationId, member: OnlineMember): OnlineMember {
        val card = try {
            val response = pages.get(stationId, PROFILE_BY_NUMBER_PATH + member.memberNumber, PROFILE_LIMIT)
            parser.parseProfile(response.body, pages.origin(stationId))
        } catch (_: JSONException) {
            null
        } ?: return member
        val shortened = member.username.removeSuffix(TRUNCATION_MARK)
        if (card.memberNumber != member.memberNumber || !card.username.startsWith(shortened, ignoreCase = true)) {
            return member
        }
        return member.copy(username = card.username, isNameTruncated = false)
    }

    override suspend fun members(stationId: StationId, query: String, sort: MemberListSort, start: Int): MembersPage =
        withContext(Dispatchers.IO) {
            require(start >= 0)
            val order = if (sort == MemberListSort.Name) "ASC" else "DESC"
            val path = "$MEMBERS_PATH&mode=${sort.query}&order=$order&namepart=${encode(query.take(MAX_NAME_CHARACTERS))}&start=$start"
            communityParser.parseMembersPage(pages.get(stationId, path, MEMBERS_LIMIT).body, pages.origin(stationId))
        }

    override suspend fun calendar(stationId: StationId): List<CalendarDay> = withContext(Dispatchers.IO) {
        communityParser.parseCalendar(pages.get(stationId, CALENDAR_PATH, CALENDAR_LIMIT).body, pages.origin(stationId))
    }

    override suspend fun profileEditForm(stationId: StationId): ProfileEditForm = withContext(Dispatchers.IO) {
        if (!pages.hasSession(stationId)) throw FavoritesAuthenticationRequiredException()
        val origin = pages.origin(stationId)
        val page = membersOnly(stationId) { pages.get(stationId, PROFILE_EDIT_PATH, PROFILE_EDIT_LIMIT) }
        catalogParser.parseProfileEditForm(page.body, origin, page.declaredCharset) ?: throw signedOutOrUnavailable(page.body, origin, stationId)
    }

    override suspend fun saveProfile(stationId: StationId, form: ProfileEditForm, edited: EditableProfile): ProfileEditForm =
        withContext(Dispatchers.IO) {
            if (!pages.hasSession(stationId)) throw FavoritesAuthenticationRequiredException()
            // The form's own address is the only place the member's details are sent.
            val action = URI(form.actionPath)
            if (action.path != "/modules.php" || queryValue(action.rawQuery, "name") != "Your_Account") {
                throw IOException("Profile form posts elsewhere")
            }
            val fields = catalogParser.profileFormFields(form, edited)
            membersOnly(stationId) {
                pages.postForm(
                    stationId,
                    form.actionPath,
                    fields,
                    PROFILE_EDIT_LIMIT,
                    charset = form.charset,
                    referer = PROFILE_EDIT_PATH,
                )
            }
            profileEditForm(stationId)
        }

    /** Reports a 403 from a members-only page as an ended session only when the home page confirms it. */
    private fun <T> membersOnly(stationId: StationId, request: () -> T): T = try {
        request()
    } catch (failure: StationHttpException) {
        if (failure.status == STATION_HTTP_FORBIDDEN && pages.endSessionIfSignedOut(stationId, sessionEvidence)) {
            throw FavoritesAuthenticationRequiredException()
        }
        throw failure
    }

    private fun signedOutOrUnavailable(html: String, origin: String, stationId: StationId): IOException =
        if (favoritesParser.showsSignedOutVisitor(html, origin)) {
            pages.expireSession(stationId)
            FavoritesAuthenticationRequiredException()
        } else {
            StationFormUnavailableException()
        }

    private fun queryValue(query: String?, name: String): String? = query
        ?.split('&')
        ?.mapNotNull { part -> part.split('=', limit = 2).takeIf { it.size == 2 } }
        ?.firstOrNull { it[0] == name }
        ?.get(1)

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private companion object {
        const val PROFILE_PATH = "/modules/Your_Profile/hoverCardAJAX.php?username="
        const val PROFILE_BY_NUMBER_PATH = "/modules/Your_Profile/hoverCardAJAX.php?u="
        const val MAX_NAME_LOOKUPS = 20
        const val MAX_UNANSWERED_LOOKUPS = 2
        const val HISTORY_PATH = "/modules/Played_History/HistTableAJAX.php"
        const val NEWS_PATH = "/modules.php?name=News"
        const val MEMBER_FAVORITES_PATH = "/modules.php?name=Favorites&user2view="
        const val RECENTLY_ADDED_PATH = "/modules.php?name=News&view=recent"
        const val ALBUM_PATH = "/modules.php?name=Album&asin="
        const val HOME_PATH = "/"
        const val MEMBERS_PATH = "/modules.php?name=Members_List&file=index"
        const val CALENDAR_PATH = "/modules.php?name=Birthdays"
        const val PROFILE_EDIT_PATH = "/modules.php?name=Your_Account&op=edituser"
        const val ALBUM_LIMIT = 1_000_000
        const val HOME_LIMIT = 2_000_000
        const val MEMBERS_LIMIT = 1_000_000
        const val CALENDAR_LIMIT = 1_000_000
        const val PROFILE_EDIT_LIMIT = 1_000_000
        val ALBUM_ID = Regex("[A-Za-z0-9_.-]{1,64}")
        const val FAVORITES_PAGE_LIMIT = 512_000
        const val FAVORITES_LIST_LIMIT = 5_000_000
        val MEMBER_NUMBER = Regex("[0-9]{1,10}")
        const val PROFILE_LIMIT = 50_000
        const val HISTORY_LIMIT = 500_000
        const val NEWS_LIMIT = 1_000_000
        const val MAX_NAME_CHARACTERS = 60
        const val HTTP_NOT_FOUND = 404
    }
}
