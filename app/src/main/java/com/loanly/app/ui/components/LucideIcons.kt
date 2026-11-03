package com.loanly.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.composables.icons.lucide.R as L

/**
 * The Lucide icons used by the app (https://lucide.dev). The library ships them as vector
 * drawables; these getters load them as [ImageVector]s so they work with [androidx.compose.material3.Icon].
 */
object Lucide {
    @Composable
    private fun v(id: Int): ImageVector = ImageVector.vectorResource(id)

    // Navigation and actions
    val House @Composable get() = v(L.drawable.lucide_ic_house)
    val Landmark @Composable get() = v(L.drawable.lucide_ic_landmark)
    val Wallet @Composable get() = v(L.drawable.lucide_ic_wallet)
    val Target @Composable get() = v(L.drawable.lucide_ic_target)
    val Settings @Composable get() = v(L.drawable.lucide_ic_settings)
    val ArrowLeft @Composable get() = v(L.drawable.lucide_ic_arrow_left)
    val ChevronRight @Composable get() = v(L.drawable.lucide_ic_chevron_right)
    val ChevronDown @Composable get() = v(L.drawable.lucide_ic_chevron_down)
    val EllipsisVertical @Composable get() = v(L.drawable.lucide_ic_ellipsis_vertical)
    val Plus @Composable get() = v(L.drawable.lucide_ic_plus)
    val Pencil @Composable get() = v(L.drawable.lucide_ic_pencil)
    val Trash @Composable get() = v(L.drawable.lucide_ic_trash_2)
    val X @Composable get() = v(L.drawable.lucide_ic_x)
    val Undo @Composable get() = v(L.drawable.lucide_ic_undo_2)
    val RefreshCw @Composable get() = v(L.drawable.lucide_ic_refresh_cw)
    val Calendar @Composable get() = v(L.drawable.lucide_ic_calendar)
    val CalendarClock @Composable get() = v(L.drawable.lucide_ic_calendar_clock)
    val SearchX @Composable get() = v(L.drawable.lucide_ic_search_x)
    val Download @Composable get() = v(L.drawable.lucide_ic_download)
    val Share @Composable get() = v(L.drawable.lucide_ic_share_2)

    // Status
    val CircleCheck @Composable get() = v(L.drawable.lucide_ic_circle_check)
    val CircleAlert @Composable get() = v(L.drawable.lucide_ic_circle_alert)
    val TriangleAlert @Composable get() = v(L.drawable.lucide_ic_triangle_alert)
    val Lightbulb @Composable get() = v(L.drawable.lucide_ic_lightbulb)
    val PartyPopper @Composable get() = v(L.drawable.lucide_ic_party_popper)
    val Flag @Composable get() = v(L.drawable.lucide_ic_flag)
    val Rocket @Composable get() = v(L.drawable.lucide_ic_rocket)
    val Lock @Composable get() = v(L.drawable.lucide_ic_lock)
    val ShieldCheck @Composable get() = v(L.drawable.lucide_ic_shield_check)
    val Info @Composable get() = v(L.drawable.lucide_ic_info)
    val Ban @Composable get() = v(L.drawable.lucide_ic_ban)

    // Money
    val Banknote @Composable get() = v(L.drawable.lucide_ic_banknote)
    val PiggyBank @Composable get() = v(L.drawable.lucide_ic_piggy_bank)
    val ReceiptText @Composable get() = v(L.drawable.lucide_ic_receipt_text)
    val CreditCard @Composable get() = v(L.drawable.lucide_ic_credit_card)
    val Percent @Composable get() = v(L.drawable.lucide_ic_percent)
    val Coins @Composable get() = v(L.drawable.lucide_ic_coins)
    val HandCoins @Composable get() = v(L.drawable.lucide_ic_hand_coins)
    val Calculator @Composable get() = v(L.drawable.lucide_ic_calculator)
    val ChartLine @Composable get() = v(L.drawable.lucide_ic_chart_line)
    val Tag @Composable get() = v(L.drawable.lucide_ic_tag)

    // Messages and account
    val MessageSquareText @Composable get() = v(L.drawable.lucide_ic_message_square_text)
    val Mail @Composable get() = v(L.drawable.lucide_ic_mail)
    val Phone @Composable get() = v(L.drawable.lucide_ic_phone)
    val CircleUser @Composable get() = v(L.drawable.lucide_ic_circle_user)
    val KeyRound @Composable get() = v(L.drawable.lucide_ic_key_round)
    val LogOut @Composable get() = v(L.drawable.lucide_ic_log_out)
    val Cloud @Composable get() = v(L.drawable.lucide_ic_cloud)
    val CloudUpload @Composable get() = v(L.drawable.lucide_ic_cloud_upload)
    val CloudDownload @Composable get() = v(L.drawable.lucide_ic_cloud_download)
    val CloudOff @Composable get() = v(L.drawable.lucide_ic_cloud_off)
    val Crown @Composable get() = v(L.drawable.lucide_ic_crown)
    val Eye @Composable get() = v(L.drawable.lucide_ic_eye)
    val EyeOff @Composable get() = v(L.drawable.lucide_ic_eye_off)
    val Fingerprint @Composable get() = v(L.drawable.lucide_ic_fingerprint_pattern)

    // Appearance
    val Sun @Composable get() = v(L.drawable.lucide_ic_sun)
    val Moon @Composable get() = v(L.drawable.lucide_ic_moon)
    val SunMoon @Composable get() = v(L.drawable.lucide_ic_sun_moon)
    val Palette @Composable get() = v(L.drawable.lucide_ic_palette)

    // Loan types, expense categories and income sources
    val Car @Composable get() = v(L.drawable.lucide_ic_car)
    val User @Composable get() = v(L.drawable.lucide_ic_user)
    val GraduationCap @Composable get() = v(L.drawable.lucide_ic_graduation_cap)
    val Gem @Composable get() = v(L.drawable.lucide_ic_gem)
    val Building @Composable get() = v(L.drawable.lucide_ic_building)
    val Building2 @Composable get() = v(L.drawable.lucide_ic_building_2)
    val Smartphone @Composable get() = v(L.drawable.lucide_ic_smartphone)
    val ShoppingBasket @Composable get() = v(L.drawable.lucide_ic_shopping_basket)
    val ShoppingCart @Composable get() = v(L.drawable.lucide_ic_shopping_cart)
    val ShoppingBag @Composable get() = v(L.drawable.lucide_ic_shopping_bag)
    val Zap @Composable get() = v(L.drawable.lucide_ic_zap)
    val Wifi @Composable get() = v(L.drawable.lucide_ic_wifi)
    val Fuel @Composable get() = v(L.drawable.lucide_ic_fuel)
    val Shield @Composable get() = v(L.drawable.lucide_ic_shield)
    val HeartPulse @Composable get() = v(L.drawable.lucide_ic_heart_pulse)
    val SprayCan @Composable get() = v(L.drawable.lucide_ic_spray_can)
    val Users @Composable get() = v(L.drawable.lucide_ic_users)
    val Tv @Composable get() = v(L.drawable.lucide_ic_tv)
    val Utensils @Composable get() = v(L.drawable.lucide_ic_utensils)
    val Clapperboard @Composable get() = v(L.drawable.lucide_ic_clapperboard)
    val Dumbbell @Composable get() = v(L.drawable.lucide_ic_dumbbell)
    val Plane @Composable get() = v(L.drawable.lucide_ic_plane)
    val Shapes @Composable get() = v(L.drawable.lucide_ic_shapes)
    val Briefcase @Composable get() = v(L.drawable.lucide_ic_briefcase)
    val Store @Composable get() = v(L.drawable.lucide_ic_store)
    val Laptop @Composable get() = v(L.drawable.lucide_ic_laptop)
}
