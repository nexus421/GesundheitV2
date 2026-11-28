package nieserverwaltung.service

import nieserverwaltung.App
import nieserverwaltung.UserError
import nieserverwaltung.db.Offices
import nieserverwaltung.db.Sites
import nieserverwaltung.db.Sneezes
import nieserverwaltung.db.Users
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

data class Site(val id: Int, val name: String)
data class Office(val id: Int, val siteId: Int, val name: String)

data class PlaceList(val sites: List<Site>, val offices: List<Office>) {
    val multiSite get() = sites.size > 1
    fun site(id: Int) = sites.firstOrNull { it.id == id }
    fun office(id: Int?) = offices.firstOrNull { it.id == id }

    /** Anzeigename eines Büros, bei mehreren Standorten mit Standort. */
    fun label(officeId: Int?): String {
        val o = office(officeId) ?: return "?"
        return if (multiSite) "${o.name} (${site(o.siteId)?.name})" else o.name
    }

    fun workplaceLabel(officeId: Int?, home: Boolean): String = if (home) "Home-Office" else label(officeId)

    /** Kurzform für die Kachel. */
    fun short(officeId: Int?, home: Boolean): String = if (home) "Home-Office" else office(officeId)?.name ?: "?"
}

/** Standorte und Büros (SPEC 2, 3.3). */
class Places(private val app: App) {
    companion object {
        fun checkName(raw: String, what: String): String {
            val n = raw.trim().replace(Regex("\\s+"), " ")
            if (n.length !in 1..40) throw UserError("$what: 1 bis 40 Zeichen.")
            if (n.any { it.isISOControl() }) throw UserError("$what: ungültige Zeichen.")
            return n
        }
    }

    fun list(): PlaceList = app.db.read {
        PlaceList(
            Sites.selectAll().orderBy(Sites.name).map { Site(it[Sites.id], it[Sites.name]) },
            Offices.selectAll().orderBy(Offices.name).map { Office(it[Offices.id], it[Offices.siteId], it[Offices.name]) },
        )
    }

    fun addSite(name: String) {
        val n = checkName(name, "Standort")
        app.db.write {
            if (!Sites.selectAll().where { Sites.name eq n }.empty()) throw UserError("Diesen Standort gibt es schon.")
            Sites.insert {
                it[Sites.name] = n
                it[createdAt] = app.clock.millis()
            }
        }
    }

    fun renameSite(id: Int, name: String) {
        val n = checkName(name, "Standort")
        app.db.write {
            if (!Sites.selectAll().where { (Sites.name eq n) and (Sites.id neq id) }.empty()) throw UserError("Diesen Standort gibt es schon.")
            Sites.update({ Sites.id eq id }) { it[Sites.name] = n }
        }
        app.events.todayChanged()
    }

    fun deleteSite(id: Int) = app.db.write {
        if (!Offices.selectAll().where { Offices.siteId eq id }.empty()) throw UserError("Der Standort hat noch Büros. Bitte erst die Büros löschen.")
        Sites.deleteWhere { Sites.id eq id }
    }

    fun addOffice(siteId: Int, name: String) {
        val n = checkName(name, "Büro")
        app.db.write {
            if (Sites.selectAll().where { Sites.id eq siteId }.empty()) throw UserError("Unbekannter Standort.")
            if (!Offices.selectAll().where { (Offices.siteId eq siteId) and (Offices.name eq n) }.empty()) {
                throw UserError("Dieses Büro gibt es an diesem Standort schon.")
            }
            Offices.insert {
                it[Offices.siteId] = siteId
                it[Offices.name] = n
                it[createdAt] = app.clock.millis()
            }
        }
    }

    fun renameOffice(id: Int, name: String) {
        val n = checkName(name, "Büro")
        app.db.write {
            val siteId = Offices.selectAll().where { Offices.id eq id }.singleOrNull()?.get(Offices.siteId) ?: throw UserError("Unbekanntes Büro.")
            if (!Offices.selectAll().where { (Offices.siteId eq siteId) and (Offices.name eq n) and (Offices.id neq id) }.empty()) {
                throw UserError("Dieses Büro gibt es an diesem Standort schon.")
            }
            Offices.update({ Offices.id eq id }) { it[Offices.name] = n }
        }
        app.events.todayChanged()
    }

    /** Löschen nur, wenn niemand dort arbeitet und kein Nieser darauf verweist. */
    fun deleteOffice(id: Int) = app.db.write {
        if (!Users.selectAll().where { Users.workOfficeId eq id }.empty()) throw UserError("Dort ist noch jemand als Arbeitsort eingetragen. Nur Umbenennen ist möglich.")
        val used = !Sneezes.selectAll().where {
            (Sneezes.sneezerOfficeId eq id) or (Sneezes.reporterOfficeId eq id) or (Sneezes.witnessOfficeId eq id)
        }.empty()
        if (used) throw UserError("Auf dieses Büro verweisen Nieser. Nur Umbenennen ist möglich.")
        Offices.deleteWhere { Offices.id eq id }
    }
}
