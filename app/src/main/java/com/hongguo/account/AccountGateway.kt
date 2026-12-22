package com.hongguo.account

import com.hongguo.account.protocol.AccountCredentials
import com.hongguo.account.protocol.CloudFavorite
import com.hongguo.account.protocol.CloudLike
import com.hongguo.account.protocol.CloudProfile
import com.hongguo.account.protocol.CloudProgress
import com.hongguo.account.protocol.CloudReservation
import com.hongguo.account.protocol.CloudStats
import com.hongguo.account.protocol.GuessBatch
import com.hongguo.account.protocol.GuessCursor
import com.hongguo.account.protocol.GuessImpression
import com.hongguo.account.protocol.PhoneLogin
import com.hongguo.account.protocol.RelatedWork
import com.hongguo.account.protocol.ReservationOrigin
import com.hongguo.account.protocol.WebLogin
import com.hongguo.account.protocol.WebsiteProfile

/** A small injectable boundary keeps auth, persistence and account-switch tests off the network. */
internal interface AccountGateway {
    fun prepareCredentials(credentials: AccountCredentials): AccountCredentials
    fun profile(credentials: AccountCredentials, onWebsite: (WebsiteProfile) -> Unit = {}): CloudProfile
    fun history(credentials: AccountCredentials): List<CloudProgress>
    fun favorites(credentials: AccountCredentials): List<CloudFavorite>
    /** Lightweight shelf check used before/after favorite writes; defaults to [favorites] for test doubles. */
    fun favoriteShelf(credentials: AccountCredentials): List<CloudFavorite> = favorites(credentials)
    fun reservations(credentials: AccountCredentials, online: Boolean): List<CloudReservation>
    fun reservationsForConfirmation(credentials: AccountCredentials, online: Boolean): List<CloudReservation> =
        reservations(credentials, online)
    fun readHistory(credentials: AccountCredentials): List<CloudProgress>
    fun likes(credentials: AccountCredentials): List<CloudLike>
    fun stats(credentials: AccountCredentials): CloudStats
    fun setFavorite(credentials: AccountCredentials, id: String, add: Boolean)
    fun reserve(credentials: AccountCredentials, work: RelatedWork)
    fun cancelReservation(credentials: AccountCredentials, reservation: CloudReservation, origin: ReservationOrigin)
    fun upload(credentials: AccountCredentials, progress: CloudProgress, episodeCount: Int)
    /** 猜你喜欢；credentials 为 null 时请求匿名推荐流。 */
    fun recommendations(credentials: AccountCredentials?, cursor: GuessCursor): GuessBatch
    /** 尽力上报已展示的推荐卡片曝光统计；测试替身默认忽略。 */
    fun reportRecommendationImpressions(credentials: AccountCredentials?, impressions: List<GuessImpression>) {}
    fun cancelAll()
}

internal interface AccountLogin {
    fun qr(): WebLogin.Qr
    fun poll(): Boolean
    fun credentials(): AccountCredentials
    fun send(number: String): PhoneLogin.Sent
    fun verify(code: String): AccountCredentials
    fun cancel()
}
