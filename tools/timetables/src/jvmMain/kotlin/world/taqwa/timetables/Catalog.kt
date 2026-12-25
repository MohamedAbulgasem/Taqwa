package world.taqwa.timetables

import kotlinx.datetime.LocalDate
import java.io.File

/** The ten languages the site and the app are written in, in the app's order ([world.taqwa.app.i18n.UiLanguage]). */
val SITE_LANGUAGES = listOf("en", "ar", "fr", "tr", "id", "ur", "bn", "fa", "ms", "hi")

/**
 * One city of the curated list, resolved against the app's own city data: the coordinates, the
 * time zone, the country and its first-level region ([admin1]) always come from the app's
 * `cities.csv`, and the names from its `city-names-<lang>.csv`, unless the list overrides a name
 * it knows to be wrong. Malay has no such file in the app, so the list's own names are the only
 * source of every city's name in Malay. [region] is the site's own grouping of countries
 * ([Regions]).
 */
data class City(
    val slug: String,
    val id: Int,
    val countryCode: String,
    val region: String,
    val latitude: Double,
    val longitude: Double,
    val timeZone: String,
    /** English first, then the others in the list's order. */
    val languages: List<String>,
    /** The languages whose home page lists this city. */
    val featured: Set<String>,
    private val names: Map<String, String>,
    /** The city's first-level region as the app's city list names it (the engine's `admin1`). */
    val admin1: String? = null,
    /**
     * Its name in each site language the rule of [names] gives one in, a page language or not: what another
     * language's index and checks page call it when it has no page there (the owner's decision of 25 November 2026).
     */
    private val labels: Map<String, String> = names,
    /**
     * A day the city's page stood, from the list (ruling R341), or null where it has had none yet: with a day here the
     * city keeps its page's address when its checked days end ([Document]'s `waiting`).
     */
    val stood: LocalDate? = null,
) {
    fun name(language: String): String = names.getValue(language)

    /** Its name in [language] by the rule its pages' names follow, or null where neither the list nor the app has one. */
    fun label(language: String): String? = names[language] ?: labels[language]
}

class CatalogError(problems: List<String>) :
    IllegalStateException("The city list has ${problems.size} problem(s):\n" + problems.joinToString("\n") { "  - $it" })

/**
 * Reads `site/cities.tsv`, one city per line, tab-separated:
 *
 *     slug  id  languages  featured  names  stood
 *
 * `languages` and `featured` are space-separated language codes; `names` is `lang=Name` pairs
 * separated by `;`. Where the app names the city (English in `cities.csv`, eight languages in their
 * `city-names-<lang>.csv`), a pair only corrects a name the app's data has wrong; in Malay, which has
 * no city file in the app, the pairs are the only source of every city's name, and `CityLabelsTest`
 * fails a city without its Persian, Malay or Hindi name. `stood` is a day the city's page stood, or
 * `-` for a row that has had none yet (ruling R341). Lines starting with `#` are comments.
 *
 * There is no Asr or method column: a page shows what the app shows a user there who has changed
 * nothing, and the app's engine decides both from the place.
 *
 * Every problem in the file is collected and reported together, so one run shows them all.
 */
object Catalog {

    private val SLUG = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")

    /** `/prayer-times/how-taqwa-checks/` is the "How Taqwa checks" page (spec §5), so no city may take it. */
    const val CHECKS_PAGE_SLUG = "how-taqwa-checks"

    fun load(listFile: File, appFiles: File): List<City> {
        val cities = readCsv(File(appFiles, "cities.csv")).associateBy { it.getValue("id").toInt() }
        val localNames = SITE_LANGUAGES.filter { it != "en" }.associateWith { language ->
            val file = File(appFiles, "city-names-$language.csv")
            if (file.isFile) readCsv(file).associate { it.getValue("id").toInt() to it.getValue("name") } else emptyMap()
        }

        val problems = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        val result = mutableListOf<City>()

        listFile.readLines().forEachIndexed { index, raw ->
            val line = raw.trimEnd()
            if (line.isBlank() || line.trimStart().startsWith("#")) return@forEachIndexed
            val where = "line ${index + 1}"
            val cells = line.split('\t').map { it.trim() } + List(6) { "" }
            val (slug, idText, languagesText, featuredText, namesText) = cells

            if (!SLUG.matches(slug)) problems += "$where: slug '$slug' must be lowercase letters, digits and hyphens"
            if (slug == CHECKS_PAGE_SLUG) problems += "$where: the slug $slug is reserved for the checks page"
            if (!seen.add(slug)) problems += "$where: duplicate slug $slug"

            val id = idText.toIntOrNull()
            val row = id?.let(cities::get)
            if (row == null) {
                problems += "$where: unknown city id $idText"
                return@forEachIndexed
            }

            val languages = languagesText.split(' ').filter { it.isNotBlank() }
            languages.filter { it !in SITE_LANGUAGES }.forEach { problems += "$where: unknown language $it" }
            if ("en" !in languages) problems += "$where: $slug has no English page"
            val featured = featuredText.split(' ').filter { it.isNotBlank() }.toSet()
            featured.filter { it !in languages }.forEach { problems += "$where: $slug is featured in $it but has no $it page" }

            val overrides = namesText.split(';').filter { it.contains('=') }.associate {
                it.substringBefore('=').trim() to it.substringAfter('=').trim()
            }
            // A day the city's page stood, or nothing yet: the run says when a row that has its page lacks one.
            val stoodText = cells[5]
            val stood = if (stoodText.isEmpty() || stoodText == "-") null else LocalDate.Formats.ISO.parseOrNull(stoodText)
            if (stood == null && stoodText.isNotEmpty() && stoodText != "-") {
                problems += "$where: stood '$stoodText' is not a date (YYYY-MM-DD) or -"
            }
            // The name in every site language, by one rule: the list's override, else the app's (English from
            // cities.csv). A page language must have one; any other may lack it, and then another index names the
            // city in English.
            val labels = SITE_LANGUAGES.mapNotNull { language ->
                val name = overrides[language]
                    ?: if (language == "en") row.getValue("name") else localNames.getValue(language)[id]
                name?.takeIf { it.isNotBlank() }?.let { language to it }
            }.toMap()
            val names = mutableMapOf<String, String>()
            for (language in languages.filter { it in SITE_LANGUAGES }) {
                val name = labels[language]
                if (name == null) problems += "$where: $slug has no $language name; add $language=… to its names"
                else names[language] = name
            }

            val country = row.getValue("countryCode")
            val region = Regions.of(country)
            if (region == null) problems += "$where: no region for country $country; add it to Regions"

            result += City(
                slug = slug,
                id = id,
                countryCode = country,
                region = region ?: "",
                latitude = row.getValue("lat").toDouble(),
                longitude = row.getValue("lon").toDouble(),
                timeZone = row.getValue("tz"),
                languages = listOf("en") + languages.filter { it != "en" && it in SITE_LANGUAGES },
                featured = featured,
                names = names,
                admin1 = row.getValue("region").ifEmpty { null },
                labels = labels,
                stood = stood,
            )
        }
        if (problems.isNotEmpty()) throw CatalogError(problems)
        return result
    }

    /** The app's files are plain comma-separated with a header row and no quoting. */
    private fun readCsv(file: File): List<Map<String, String>> {
        val lines = file.readLines().filter { it.isNotBlank() }
        val header = lines.first().split(',')
        return lines.drop(1).map { line -> header.zip(line.split(',')).toMap() }
    }
}

/** How the city index groups countries. The keys are the site's; their names live in each
 * language's `meta.json`. */
object Regions {
    val ORDER = listOf(
        "middle-east", "north-africa", "turkiye-central-asia", "south-asia", "southeast-asia",
        "africa", "europe", "americas", "oceania",
    )

    private val BY_COUNTRY: Map<String, String> = buildMap {
        listOf("SA", "AE", "KW", "QA", "BH", "OM", "JO", "PS", "LB", "SY", "IQ", "YE").forEach { put(it, "middle-east") }
        listOf("EG", "LY", "TN", "DZ", "MA", "MR", "SD").forEach { put(it, "north-africa") }
        listOf("TR", "UZ", "KZ", "KG", "TJ", "TM", "AZ").forEach { put(it, "turkiye-central-asia") }
        listOf("PK", "IN", "BD", "MV", "AF", "LK", "NP").forEach { put(it, "south-asia") }
        listOf("ID", "MY", "SG", "BN", "TH", "PH").forEach { put(it, "southeast-asia") }
        listOf(
            "NG", "KE", "TZ", "ET", "SO", "DJ", "SN", "ML", "NE", "BF", "GN", "CI", "TD", "GH", "ZA", "CM",
            "GM", "SL", "UG", "MZ", "MW", "ER",
        ).forEach { put(it, "africa") }
        listOf(
            "GB", "IE", "FR", "BE", "NL", "DE", "AT", "CH", "SE", "NO", "DK", "FI", "ES", "PT", "IT", "BA",
            "AL", "XK", "MK", "BG", "GR", "RU", "PL",
        ).forEach { put(it, "europe") }
        listOf("US", "CA", "MX", "BR", "AR", "TT", "GY").forEach { put(it, "americas") }
        listOf("AU", "NZ", "FJ").forEach { put(it, "oceania") }
    }

    fun of(countryCode: String): String? = BY_COUNTRY[countryCode]
}
