package nieserverwaltung.db

import org.jetbrains.exposed.v1.core.Table

object GroupSettings : Table("group_settings") {
    val id = integer("id")
    val name = text("name")
    val timezone = text("timezone")
    val setupDone = bool("setup_done")
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(id)
}

object Counters : Table("counter") {
    val name = text("name")
    val value = long("value")
    override val primaryKey = PrimaryKey(name)
}

object Sites : Table("site") {
    val id = integer("id").autoIncrement()
    val name = text("name")
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(id)
}

object Offices : Table("office") {
    val id = integer("id").autoIncrement()
    val siteId = integer("site_id")
    val name = text("name")
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(id)
}

object Users : Table("app_user") {
    val id = integer("id").autoIncrement()
    val username = text("username")
    val passwordHash = text("password_hash")
    val mustChangePassword = bool("must_change_password")
    val role = text("role")
    val status = text("status")
    val displayName = text("display_name").nullable()
    val avatarKind = text("avatar_kind").nullable()
    val avatarRef = text("avatar_ref").nullable()
    val birthMonth = integer("birth_month").nullable()
    val birthDay = integer("birth_day").nullable()
    val workOfficeId = integer("work_office_id").nullable()
    val workHomeOffice = bool("work_home_office")
    val badgeNo = integer("badge_no").nullable()
    val swornAt = long("sworn_at").nullable()
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(id)
}

object Sessions : Table("session") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id")
    val tokenHash = text("token_hash")
    val csrfToken = text("csrf_token")
    val createdAt = long("created_at")
    val expiresAt = long("expires_at")
    val lastSeenAt = long("last_seen_at")
    override val primaryKey = PrimaryKey(id)
}

object RuleVersions : Table("rule_version") {
    val id = integer("id").autoIncrement()
    val version = text("version")
    val major = integer("major")
    val minor = integer("minor")
    val textMarkdown = text("text_markdown")
    val validFrom = long("valid_from")
    val createdByRequestId = integer("created_by_request_id").nullable()
    override val primaryKey = PrimaryKey(id)
}

object Signatures : Table("signature") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id")
    val ruleVersionId = integer("rule_version_id")
    val imagePng = binary("image_png").nullable()
    val signedAt = long("signed_at")
    val kind = text("kind")
    override val primaryKey = PrimaryKey(id)
}

object Sneezes : Table("sneeze") {
    val id = integer("id").autoIncrement()
    val caseYear = integer("case_year")
    val caseSeq = integer("case_seq")
    val day = text("day")
    val userId = integer("user_id")
    val reporterId = integer("reporter_id")
    val weight = integer("weight")
    val createdAt = long("created_at")
    val sneezerOfficeId = integer("sneezer_office_id").nullable()
    val sneezerHome = bool("sneezer_home")
    val reporterOfficeId = integer("reporter_office_id").nullable()
    val reporterHome = bool("reporter_home")
    val witnessId = integer("witness_id").nullable()
    val witnessOfficeId = integer("witness_office_id").nullable()
    val witnessHome = bool("witness_home").nullable()
    val witnessKind = text("witness_kind").nullable()
    val witnessedAt = long("witnessed_at").nullable()
    val status = text("status")
    override val primaryKey = PrimaryKey(id)
}

object Requests : Table("request") {
    val id = integer("id").autoIncrement()
    val kind = text("kind")
    val createdBy = integer("created_by")
    val day = text("day").nullable()
    val targetUserId = integer("target_user_id").nullable()
    val status = text("status")
    override val primaryKey = PrimaryKey(id)
}

object Exclusions : Table("exclusion") {
    val userId = integer("user_id")
    val day = text("day")
    val requestId = integer("request_id")
}

object DayClosures : Table("day_closure") {
    val day = text("day")
    val closedAt = long("closed_at")
    override val primaryKey = PrimaryKey(day)
}

object DayResults : Table("day_result") {
    val day = text("day")
    val userId = integer("user_id")
    val raw = integer("raw")
    val counted = integer("counted")
    val factor = integer("factor")
    val sabotage = integer("sabotage")
    val points = integer("points")
    val isWinner = bool("is_winner")
    override val primaryKey = PrimaryKey(day, userId)
}

object Awards : Table("award") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id")
    val kind = text("kind")
    val year = integer("year")
    val day = text("day").nullable()
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(id)
}
