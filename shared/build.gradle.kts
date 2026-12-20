import java.math.BigDecimal

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    // SKIE 0.10.16 (gradle/libs.versions.toml) : Flow, enums et classes scellées lisibles en Swift.
    // Appliqué ici seulement, le module qui produit le framework iOS (https://skie.touchlab.co/Installation).
    alias(libs.plugins.skie)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
}

// Base du téléphone (tâche 28, docs/cadrage.md:186) : schéma et requêtes SQL dans src/commonMain/sqldelight/.
sqldelight {
    databases {
        create("BaseCarnet") {
            packageName.set("app.veganbrain.donnees.sql")
        }
    }
}

// SKIE collecte et envoie par défaut des statistiques de build, Git compris. Tout est coupé, collecte
// et envoi (https://skie.touchlab.co/Analytics, « Disabling SKIE analytics », lu le 2026-11-28).
skie {
    analytics {
        enabled.set(false)
    }
}

// Adresse de contact du User-Agent OFF (OFF-02, docs/criteres.md:195).
// La vraie valeur vit hors du dépôt, dans ~/.gradle/gradle.properties, rangée par
// scripts/installer-secrets.sh. Sans elle (CI, autre poste), l'adresse fictive ci-dessous.
// Le plugin Android KMP n'a pas de BuildConfig : on génère un fichier Kotlin commun.
val contactOff = providers.gradleProperty("veganbrain.offContact").orElse("contact@exemple.invalid")
val dossierGenere = layout.buildDirectory.dir("generated/veganbrain/commonMain/kotlin")

val genererContactOff = tasks.register("genererContactOff") {
    val adresse = contactOff
    val sortie = dossierGenere
    inputs.property("adresse", adresse)
    outputs.dir(sortie)
    doLast {
        val valeur = adresse.get()
        // Forme simple et sans guillemet ni « $ » : la valeur est recopiée dans du code Kotlin.
        // Le message ne cite pas la valeur, pour qu'elle n'apparaisse dans aucun journal.
        require(valeur.matches(Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]+"""))) {
            "veganbrain.offContact n'a pas la forme d'une adresse e-mail."
        }
        val fichier = sortie.get().file("app/veganbrain/donnees/ContactOff.kt").asFile
        fichier.parentFile.mkdirs()
        fichier.writeText(
            """
            |// Fichier généré par la tâche genererContactOff (shared/build.gradle.kts). Ne pas modifier.
            |package app.veganbrain.donnees
            |
            |internal object ContactOff {
            |    const val ADRESSE: String = "$valeur"
            |}
            |""".trimMargin()
        )
    }
}

// Adresse du serveur (tâche 28). Ce n'est pas un secret, mais elle porte le nom du compte Cloudflare, et le dépôt
// est public : elle est rangée comme l'adresse de contact ci-dessus. Sans elle, aucun serveur ne répond.
val serveur = providers.gradleProperty("veganbrain.serveur").orElse("https://serveur.exemple.invalid")

val genererServeur = tasks.register("genererServeur") {
    val adresse = serveur
    val sortie = layout.buildDirectory.dir("generated/veganbrain/serveur/kotlin")
    inputs.property("adresse", adresse)
    outputs.dir(sortie)
    doLast {
        val valeur = adresse.get()
        require(valeur.matches(Regex("""https://[a-z0-9.-]+"""))) {
            "veganbrain.serveur n'a pas la forme https://nom.domaine, sans « / » final."
        }
        val fichier = sortie.get().file("app/veganbrain/donnees/Serveur.kt").asFile
        fichier.parentFile.mkdirs()
        fichier.writeText(
            """
            |// Fichier généré par la tâche genererServeur (shared/build.gradle.kts). Ne pas modifier.
            |package app.veganbrain.donnees
            |
            |internal object Serveur {
            |    const val ADRESSE: String = "$valeur"
            |}
            |""".trimMargin()
        )
    }
}

// Jetons du design system (tâche 9) : docs/design/tokens.json → Jetons.kt, constantes neutres
// (sans Compose) en commonMain, lues par le thème Compose d'androidApp et par le test A11-01.
// Le fichier généré ne contient que des valeurs du json : l'UI n'écrit aucune valeur en dur.
val fichierJetons = rootProject.layout.projectDirectory.file("docs/design/tokens.json")

val genererJetons = tasks.register("genererJetons") {
    val entree = fichierJetons
    val sortie = layout.buildDirectory.dir("generated/veganbrain/jetons/kotlin")
    inputs.file(entree)
    outputs.dir(sortie)
    doLast {
        @Suppress("UNCHECKED_CAST")
        val json = groovy.json.JsonSlurper().parse(entree.asFile, "UTF-8") as Map<String, Any?>
        val fichier = sortie.get().file("app/veganbrain/design/Jetons.kt").asFile
        fichier.parentFile.mkdirs()
        fichier.writeText(GenerateurJetons(json).kotlin())
    }
}

// Les mêmes jetons en Swift (tâche 13) : Jetons.swift, compilé dans l'app iOS (iosApp/project.yml).
// Lancée par le script « Module partagé » du projet Xcode, et par la CI avant XcodeGen.
val genererJetonsSwift = tasks.register("genererJetonsSwift") {
    val entree = fichierJetons
    val sortie = layout.buildDirectory.file("generated/veganbrain/jetons/swift/Jetons.swift")
    inputs.file(entree)
    outputs.file(sortie)
    doLast {
        @Suppress("UNCHECKED_CAST")
        val json = groovy.json.JsonSlurper().parse(entree.asFile, "UTF-8") as Map<String, Any?>
        val fichier = sortie.get().asFile
        fichier.parentFile.mkdirs()
        fichier.writeText(GenerateurJetons(json).swift())
    }
}

// Cas de fusion communs au Worker et au téléphone (docs/cas-fusion.json, niveau C de docs/criteres.md), mis en
// constante pour commonTest : lire un fichier du dépôt n'a pas d'équivalent commun sur simulateur iOS.
val genererCasFusion = tasks.register("genererCasFusion") {
    val entree = rootProject.layout.projectDirectory.file("docs/cas-fusion.json")
    val sortie = layout.buildDirectory.dir("generated/veganbrain/casFusion/kotlin")
    inputs.file(entree)
    outputs.dir(sortie)
    doLast {
        val json = entree.asFile.readText()
        require("\"\"\"" !in json && '$' !in json) { "cas-fusion.json : guillemets triples et « $ » interdits." }
        val fichier = sortie.get().file("app/veganbrain/donnees/CasFusion.kt").asFile
        fichier.parentFile.mkdirs()
        fichier.writeText("package app.veganbrain.donnees\n\ninternal const val CAS_FUSION: String = \"\"\"$json\"\"\"\n")
    }
}

kotlin {
    jvmToolchain(17)

    jvm()

    android {
        namespace = "app.veganbrain.shared"
        compileSdk = 37
        minSdk = 26
    }

    // Framework lu par l'app iOS, en intégration directe : le script du projet Xcode appelle
    // embedAndSignAppleFrameworkForXcode (https://kotlinlang.org/docs/multiplatform/multiplatform-direct-integration.html).
    // Nom « Partage » : un framework nommé « shared » entre en conflit avec SKIE (touchlab/SKIE#131).
    // Statique, comme le modèle KMP-App-Template de JetBrains : rien à embarquer dans l'app.
    listOf(iosArm64(), iosSimulatorArm64()).forEach { cible ->
        cible.binaries.framework {
            baseName = "Partage"
            isStatic = true
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(genererContactOff)
            kotlin.srcDir(genererServeur)
            kotlin.srcDir(genererJetons)
            dependencies {
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.ktor.client.core)
                implementation(libs.sqldelight.coroutines)
            }
        }
        androidMain.dependencies {
            implementation(libs.sqldelight.android.driver)
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.sqldelight.native.driver)
            implementation(libs.ktor.client.darwin)
        }
        commonTest {
            kotlin.srcDir(genererCasFusion)
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.kotlinx.coroutines.test)
                implementation(libs.turbine)
                implementation(libs.ktor.client.mock)
            }
        }
        jvmTest.dependencies {
            implementation(libs.sqldelight.sqlite.driver)
        }
    }
}

// Tests JVM sur JUnit Platform, comme le spike de mutation (spikes/mutation-kmp/) : kotlin("test") tire
// alors kotlin-test-junit5, et Pitest les lit par pitest-junit5-plugin.
tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
}

// Mutation (tâche 17), reprise de spikes/mutation-kmp/build.gradle.kts. Le plugin Gradle de Pitest ne
// prend pas KMP en charge (szpak/gradle-pitest-plugin#234) : tâche maison qui lance la ligne de commande
// (https://pitest.org/quickstart/commandline/). L'outil et son extension JUnit 5 vont sur le classpath de
// lancement ; le code et ses tests passent par --classPath, avec --includeLaunchClasspath=false.
// Portée : le domaine (app.veganbrain.domaine), mutés seulement dans les classes `main` de la cible JVM.
// Seuil : 70 % (docs/cadrage.md:410 ; à relever à 80 % une fois stable) ; en dessous, la tâche échoue
// (--mutationThreshold). Lancée la nuit par .github/workflows/mutation.yml (docs/cadrage.md:411).
// -PtestsMutation=<motif> change les tests lancés : le témoin du workflow (scripts/ci/mutation.sh) ne
// lance que les tests du design, qui n'appellent pas le domaine, pour faire tomber le score sous le seuil.
val pitestOutil: Configuration = configurations.create("pitestOutil")

dependencies {
    pitestOutil(libs.pitest.command.line)
    pitestOutil(libs.pitest.junit5.plugin)
}

tasks.register<JavaExec>("pitest") {
    group = "verification"
    description = "Mutation (Pitest) du domaine sur la cible JVM, seuil de 70 %."
    dependsOn("jvmTestClasses")
    mainClass.set("org.pitest.mutationtest.commandline.MutationCoverageReport")
    classpath = pitestOutil
    val classesProjet = tasks.named<Test>("jvmTest").map { it.classpath }
    val rapport = layout.buildDirectory.dir("reports/pitest")
    val sources = files("src/commonMain/kotlin", "src/jvmMain/kotlin")
    val sortiesMain = kotlin.jvm().compilations.getByName("main").output.classesDirs
    val tests = providers.gradleProperty("testsMutation").orElse("app.veganbrain.*")
    doFirst { rapport.get().asFile.deleteRecursively() } // pas de rapport périmé après un échec
    argumentProviders.add(CommandLineArgumentProvider {
        listOf(
            "--reportDir", rapport.get().asFile.absolutePath,
            "--targetClasses", "app.veganbrain.domaine.*",
            "--targetTests", tests.get(),
            "--mutableCodePaths", sortiesMain.joinToString(",") { it.absolutePath },
            "--sourceDirs", sources.joinToString(",") { it.absolutePath },
            "--classPath", classesProjet.get().files.joinToString(",") { it.absolutePath },
            "--includeLaunchClasspath", "false",
            "--outputFormats", "HTML,XML",
            "--timestampedReports", "false",
            "--mutationThreshold", "70",
        )
    })
}

/**
 * Traduit docs/design/tokens.json en Kotlin (Jetons.kt). Toute forme inattendue arrête le build,
 * avec le nom du jeton en cause : on ne devine aucune valeur.
 * Unités : 1 px des maquettes = 1 dp (1 sp pour le texte) ; la conversion se fait côté Compose.
 */
class GenerateurJetons(private val json: Map<String, Any?>) {
    private val themes = listOf("clair", "sombre")
    private val formeNom = Regex("[a-z][a-z0-9]*(-[a-z0-9]+)*")
    private val formeHex = Regex("#[0-9A-Fa-f]{6}")
    private val formePx = Regex("([0-9]+)px")

    @Suppress("UNCHECKED_CAST")
    private fun Any?.objet(ou: String): Map<String, Any?> =
        this as? Map<String, Any?> ?: error("tokens.json : objet attendu pour $ou.")

    private fun Any?.liste(ou: String): List<Map<String, Any?>> =
        (this as? List<*> ?: error("tokens.json : liste attendue pour $ou.")).map { it.objet(ou) }

    private fun Map<String, Any?>.texte(cle: String, ou: String): String =
        this[cle] as? String ?: error("tokens.json : texte attendu pour $ou.$cle.")

    // Un nom doit être valable dans les deux langages : mots réservés de Kotlin
    // (https://kotlinlang.org/docs/keyword-reference.html, « Hard keywords »), puis de Swift
    // (swiftlang/swift-book, TSPL.docc/ReferenceManual/LexicalStructure.md, « Keywords and Punctuation »,
    // commit 0bb7be94c723).
    private val reserves = setOf(
        "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface",
        "is", "null", "object", "package", "return", "super", "this", "throw", "true", "try", "typealias",
        "typeof", "val", "var", "when", "while",
    ) + setOf(
        "associatedtype", "await", "borrowing", "case", "catch", "consuming", "default", "defer", "deinit",
        "enum", "extension", "fallthrough", "fileprivate", "func", "guard", "import", "init", "inout",
        "internal", "let", "nil", "nonisolated", "open", "operator", "precedencegroup", "private",
        "protocol", "public", "repeat", "rethrows", "self", "static", "struct", "subscript", "switch",
        "throws", "where",
    )
    private val declares = mutableMapOf<String, MutableSet<String>>()

    private fun nom(brut: String, ou: String): String {
        require(brut.matches(formeNom)) { "tokens.json : nom de jeton inattendu « $brut » ($ou)." }
        require(brut !in reserves) { "tokens.json : « $brut » est un mot réservé de Kotlin ou de Swift ($ou)." }
        return brut.split('-')
            .mapIndexed { i, p -> if (i == 0) p else p.replaceFirstChar(Char::uppercase) }
            .joinToString("")
    }

    /** Nom d'une déclaration : deux jetons d'un même groupe ne peuvent pas donner le même nom Kotlin. */
    private fun declaration(brut: String, ou: String, groupe: String): String {
        val n = nom(brut, ou)
        require(declares.getOrPut(groupe) { mutableSetOf() }.add(n)) {
            "tokens.json : « $brut » donne le nom « $n », déjà pris dans $groupe."
        }
        return n
    }

    /** Les six chiffres de #RRGGBB, en majuscules. */
    private fun rgb(brut: String?, ou: String): String {
        require(brut != null && brut.matches(formeHex)) { "tokens.json : couleur #RRGGBB attendue pour $ou." }
        return brut.substring(1).uppercase()
    }

    private fun hex(brut: String?, ou: String): String = "Couleur(0x" + rgb(brut, ou) + ")"

    private fun px(brut: String, ou: String): Int =
        formePx.matchEntire(brut)?.groupValues?.get(1)?.toInt()
            ?: error("tokens.json : valeur en px attendue pour $ou.")

    /** Graisse de 1 à 1000, plage que Compose (FontWeight) accepte : sinon l'échec viendrait à l'exécution. */
    private fun graisse(brut: Any?, style: String): Int =
        entier(brut, "$style.fontWeight").also {
            require(it in 1..1000) { "tokens.json : graisse hors de 1 à 1000 pour $style.fontWeight." }
        }

    private fun entier(brut: Any?, ou: String): Int =
        (brut as? Number)?.takeIf { it.toDouble() == it.toInt().toDouble() }?.toInt()
            ?: error("tokens.json : entier attendu pour $ou.")

    private fun alpha(brut: Any?, ou: String): String {
        val valeur = (brut as? Number)?.let { BigDecimal(it.toString()) }
            ?: error("tokens.json : opacité attendue pour $ou.")
        require(valeur >= BigDecimal.ZERO && valeur <= BigDecimal.ONE) {
            "tokens.json : opacité hors de [0, 1] pour $ou."
        }
        val texte = valeur.toPlainString()
        return if ('.' in texte) texte else "$texte.0"
    }

    private fun doc(usage: Any?, retrait: String): String {
        val texte = (usage as? String)?.trim().orEmpty()
        // Les commentaires Kotlin s'imbriquent : « /* » ouvrirait un commentaire, « */ » fermerait le KDoc.
        require("*/" !in texte && "/*" !in texte) { "tokens.json : « */ » et « /* » interdits dans un usage." }
        return if (texte.isEmpty()) "" else "$retrait/** $texte */\n"
    }

    fun kotlin(): String {
        val version = entier(json["version"], "version")
        val couleurs = json["color"].objet("color")
        val ids = couleurs["themes"].liste("color.themes").map { it.texte("id", "color.themes") }
        require(ids == themes) { "tokens.json : thèmes attendus $themes, trouvés $ids." }

        val bases = couleurs["tokens"].liste("color.tokens")
        val derives = couleurs["derived"].liste("color.derived")
        val nomsBases = bases.map { it.texte("name", "color.tokens") }
        val nomsDerives = derives.map { it.texte("name", "color.derived") }
        val tous = nomsBases + nomsDerives
        require(tous.size == tous.toSet().size) { "tokens.json : nom de couleur en double." }

        fun valeurBase(nomBrut: String, theme: String): String {
            val jeton = bases.first { it["name"] == nomBrut }
            return hex(jeton["value"].objet("$nomBrut.value")[theme] as? String, "$nomBrut.$theme")
        }

        val sb = StringBuilder()
        sb.append("// Fichier généré par la tâche genererJetons (shared/build.gradle.kts)\n")
        sb.append("// depuis docs/design/tokens.json, version $version. Ne pas modifier.\n")
        sb.append("package app.veganbrain.design\n\n")

        sb.append("/** Couleurs d'un thème : color.tokens (opaques) puis color.derived (avec opacité). */\n")
        sb.append("class Palette(\n")
        bases.forEach { sb.append(doc(it["usage"], "    ")).append("    val ${declaration(it.texte("name", "color.tokens"), "color.tokens", "Palette")}: Couleur,\n") }
        derives.forEach { sb.append(doc(it["usage"], "    ")).append("    val ${declaration(it.texte("name", "color.derived"), "color.derived", "Palette")}: Teinte,\n") }
        sb.append(")\n\n")

        sb.append("object Jetons {\n")
        sb.append("    const val VERSION: Int = $version\n")
        for (theme in themes) {
            sb.append("\n    val $theme: Palette = Palette(\n")
            nomsBases.forEach { n -> sb.append("        ${nom(n, "color.tokens")} = ${valeurBase(n, theme)},\n") }
            derives.forEach {
                val n = it.texte("name", "color.derived")
                val source = it.texte("color", "color.derived.$n")
                val couleur = if (source.startsWith("#")) {
                    hex(source, "$n.color")
                } else {
                    require(source in nomsBases) { "tokens.json : $n renvoie à une couleur inconnue." }
                    valeurBase(source, theme)
                }
                val a = alpha(it["alpha"].objet("color.derived.$n.alpha")[theme], "$n.alpha.$theme")
                sb.append("        ${nom(n, "color.derived")} = Teinte($couleur, $a),\n")
            }
            sb.append("    )\n")
        }

        sb.append("\n    /** spacing.tokens, en px des maquettes. */\n    object Espacements {\n")
        json["spacing"].objet("spacing")["tokens"].liste("spacing.tokens").forEach {
            val n = it.texte("name", "spacing.tokens")
            sb.append(doc(it["usage"], "        "))
                .append("        const val ${declaration(n, "spacing.tokens", "Espacements")}: Int = ${px(it.texte("value", n), n)}\n")
        }
        sb.append("    }\n")

        sb.append("\n    /** radius.tokens, en px des maquettes ; « full » devient Rayon.Complet. */\n    object Rayons {\n")
        json["radius"].objet("radius")["tokens"].liste("radius.tokens").forEach {
            val n = it.texte("name", "radius.tokens")
            val v = it.texte("value", n)
            val rayon = if (v == "full") "Rayon.Complet" else "Rayon.Px(${px(v, n)})"
            sb.append(doc(it["usage"], "        ")).append("        val ${declaration(n, "radius.tokens", "Rayons")}: Rayon = $rayon\n")
        }
        sb.append("    }\n")

        val typo = json["type"].objet("type")
        val familles = typo["families"].objet("type.families").keys
        require(familles == setOf("display", "sans")) { "tokens.json : familles attendues display et sans." }
        sb.append("\n    /** type.groups, tailles et interlignes en px des maquettes. */\n    object Textes {\n")
        typo["groups"].liste("type.groups").forEach { groupe ->
            val famille = groupe.texte("family", "type.groups")
            require(famille in familles) { "tokens.json : famille inconnue « $famille »." }
            groupe["styles"].liste("type.groups.styles").forEach {
                val n = it.texte("name", "type.styles")
                sb.append("        val ${declaration(n, "type.styles", "Textes")}: StyleTexte = StyleTexte(")
                    .append("Famille.${famille.replaceFirstChar(Char::uppercase)}, ")
                    .append("taillePx = ${px(it.texte("fontSize", n), "$n.fontSize")}, ")
                    .append("interlignePx = ${px(it.texte("lineHeight", n), "$n.lineHeight")}, ")
                    .append("graisse = ${graisse(it["fontWeight"], n)})\n")
            }
        }
        sb.append("    }\n}\n")
        return sb.toString()
    }

    /** Usage en commentaire de documentation Swift, sur une ligne. */
    private fun docSwift(usage: Any?, retrait: String): String {
        val texte = (usage as? String)?.trim().orEmpty().replace(Regex("\\s+"), " ")
        return if (texte.isEmpty()) "" else "$retrait/// $texte\n"
    }

    /**
     * Les mêmes jetons en Swift (Jetons.swift, tâche 13), avec les mêmes validations que kotlin().
     * Les types Rayon, Famille et StyleTexte sont écrits à la main (iosApp/VeganBrain/Design/TypesJetons.swift),
     * comme leurs équivalents Kotlin (shared/src/commonMain/kotlin/app/veganbrain/design/Types.kt).
     * Unités : 1 px des maquettes = 1 pt.
     */
    fun swift(): String {
        val version = entier(json["version"], "version")
        val couleurs = json["color"].objet("color")
        val ids = couleurs["themes"].liste("color.themes").map { it.texte("id", "color.themes") }
        require(ids == themes) { "tokens.json : thèmes attendus $themes, trouvés $ids." }

        val bases = couleurs["tokens"].liste("color.tokens")
        val derives = couleurs["derived"].liste("color.derived")
        val nomsBases = bases.map { it.texte("name", "color.tokens") }
        val nomsDerives = derives.map { it.texte("name", "color.derived") }
        val tous = nomsBases + nomsDerives
        require(tous.size == tous.toSet().size) { "tokens.json : nom de couleur en double." }

        fun valeurBase(nomBrut: String, theme: String): String {
            val jeton = bases.first { it["name"] == nomBrut }
            return rgb(jeton["value"].objet("$nomBrut.value")[theme] as? String, "$nomBrut.$theme")
        }

        val sb = StringBuilder()
        sb.append("// Fichier généré par la tâche genererJetonsSwift (shared/build.gradle.kts)\n")
        sb.append("// depuis docs/design/tokens.json, version $version. Ne pas modifier.\n")
        sb.append("import SwiftUI\n\n")

        sb.append("/// Couleurs d'un thème : color.tokens (opaques) puis color.derived (avec opacité).\n")
        sb.append("struct Palette: Sendable {\n")
        bases.forEach { sb.append(docSwift(it["usage"], "    ")).append("    let ${declaration(it.texte("name", "color.tokens"), "color.tokens", "Palette")}: Color\n") }
        derives.forEach { sb.append(docSwift(it["usage"], "    ")).append("    let ${declaration(it.texte("name", "color.derived"), "color.derived", "Palette")}: Color\n") }
        sb.append("}\n\n")

        sb.append("enum Jetons {\n")
        sb.append("    static let version = $version\n")
        for (theme in themes) {
            val lignes = mutableListOf<String>()
            nomsBases.forEach { n -> lignes += "        ${nom(n, "color.tokens")}: couleur(0x${valeurBase(n, theme)})" }
            derives.forEach {
                val n = it.texte("name", "color.derived")
                val source = it.texte("color", "color.derived.$n")
                val couleur = if (source.startsWith("#")) {
                    rgb(source, "$n.color")
                } else {
                    require(source in nomsBases) { "tokens.json : $n renvoie à une couleur inconnue." }
                    valeurBase(source, theme)
                }
                val a = alpha(it["alpha"].objet("color.derived.$n.alpha")[theme], "$n.alpha.$theme")
                lignes += "        ${nom(n, "color.derived")}: couleur(0x$couleur, opacite: $a)"
            }
            // Pas de virgule après le dernier argument : Swift ne l'accepte qu'à partir de la version 6.1.
            sb.append("\n    static let $theme = Palette(\n").append(lignes.joinToString(",\n")).append("\n    )\n")
        }

        sb.append("\n    /// spacing.tokens, en points.\n    enum Espacements {\n")
        json["spacing"].objet("spacing")["tokens"].liste("spacing.tokens").forEach {
            val n = it.texte("name", "spacing.tokens")
            sb.append(docSwift(it["usage"], "        "))
                .append("        static let ${declaration(n, "spacing.tokens", "Espacements")}: CGFloat = ${px(it.texte("value", n), n)}\n")
        }
        sb.append("    }\n")

        sb.append("\n    /// radius.tokens, en points ; « full » devient Rayon.complet.\n    enum Rayons {\n")
        json["radius"].objet("radius")["tokens"].liste("radius.tokens").forEach {
            val n = it.texte("name", "radius.tokens")
            val v = it.texte("value", n)
            val rayon = if (v == "full") "Rayon.complet" else "Rayon.px(${px(v, n)})"
            sb.append(docSwift(it["usage"], "        ")).append("        static let ${declaration(n, "radius.tokens", "Rayons")} = $rayon\n")
        }
        sb.append("    }\n")

        val typo = json["type"].objet("type")
        val familles = typo["families"].objet("type.families").keys
        require(familles == setOf("display", "sans")) { "tokens.json : familles attendues display et sans." }
        sb.append("\n    /// type.groups, tailles et interlignes en points.\n    enum Textes {\n")
        typo["groups"].liste("type.groups").forEach { groupe ->
            val famille = groupe.texte("family", "type.groups")
            require(famille in familles) { "tokens.json : famille inconnue « $famille »." }
            groupe["styles"].liste("type.groups.styles").forEach {
                val n = it.texte("name", "type.styles")
                sb.append("        static let ${declaration(n, "type.styles", "Textes")} = StyleTexte(")
                    .append("famille: .$famille, ")
                    .append("taillePx: ${px(it.texte("fontSize", n), "$n.fontSize")}, ")
                    .append("interlignePx: ${px(it.texte("lineHeight", n), "$n.lineHeight")}, ")
                    .append("graisse: ${graisse(it["fontWeight"], n)})\n")
            }
        }
        sb.append("    }\n")

        sb.append("\n    /// #RRGGBB de tokens.json, dans l'espace sRGB.\n")
        sb.append("    private static func couleur(_ rgb: UInt32, opacite: Double = 1) -> Color {\n")
        sb.append("        Color(\n")
        sb.append("            .sRGB,\n")
        sb.append("            red: Double((rgb >> 16) & 0xFF) / 255,\n")
        sb.append("            green: Double((rgb >> 8) & 0xFF) / 255,\n")
        sb.append("            blue: Double(rgb & 0xFF) / 255,\n")
        sb.append("            opacity: opacite\n")
        sb.append("        )\n")
        sb.append("    }\n}\n")
        return sb.toString()
    }
}
