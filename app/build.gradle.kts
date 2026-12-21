import javax.imageio.ImageIO
import java.awt.image.BufferedImage
import java.awt.AlphaComposite
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.io.File
import java.security.MessageDigest
import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// ---------------------------------------------------------------------------
// Seed ~/.android/debug.keystore tu signing/b64/part-* (neu chua co).
// APK release build o CI duoc ky cung chu ky voi ban build local ->
// ban update tai tu GitHub Releases cai DE truc tiep len ban cu.
// Fingerprint SHA-256 cua keystore duoc kiem tra: neu data hong -> build
// FAIL ngay (chu ky dung la ky vong). Muon doi keystore khac: thay cac file
// part-* va doi fingerprint tuong ung.
// Chi tao khi file chua ton tai - khong dong bo keystore ca nhan may dev.
// ---------------------------------------------------------------------------
run {
    val b64Dir = rootProject.file("signing/b64")
    val homeKeystore = File(System.getProperty("user.home"), ".android/debug.keystore")
    if (b64Dir.isDirectory && !homeKeystore.exists()) {
        val parts = b64Dir.listFiles { f: File -> f.isFile && f.name.startsWith("part-") }!!
            .sortedBy { it.name }
        require(parts.isNotEmpty()) { "signing/b64 rong - thieu file part-*" }
        val b64 = parts.joinToString("") { it.readText().filter { c -> !c.isWhitespace() } }
        val decoded = Base64.getDecoder().decode(b64)
        val sha = MessageDigest.getInstance("SHA-256").digest(decoded)
            .joinToString("") { String.format("%02x", it) }
        check(
            sha == "10e62cfb3bd5bf35157aa36261077152f550ced1b51e9b761e4a5e5c357b42bd"
        ) { "signing/b64 tao ra keystore SAI (sha256=$sha) - kiem tra lai data" }
        homeKeystore.parentFile.mkdirs()
        homeKeystore.writeBytes(decoded)
        logger.lifecycle("Seeded shared debug keystore -> ${homeKeystore.path} (sha256 OK)")
    }
}

android {
    namespace = "com.nova.browser"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.nova.browser"
        minSdk = 24
        targetSdk = 34
        versionCode = 7
        versionName = "1.2.1"
    }

    // Ky release: neu co bien moi truong (CI secrets) thi dung, neu khong thi ky bang debug keystore
    signingConfigs {
        create("release") {
            val storePath = System.getenv("NOVA_STORE_FILE")
            if (storePath != null) {
                storeFile = file(storePath)
                storePassword = System.getenv("NOVA_STORE_PASSWORD")
                keyAlias = System.getenv("NOVA_KEY_ALIAS")
                keyPassword = System.getenv("NOVA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (System.getenv("NOVA_STORE_FILE") != null) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.3")
    implementation("androidx.preference:preference-ktx:1.2.1")
}

// ============================================================================
// Launcher icons — generated from resources/logo.png at build time (pure JDK,
// no Python needed). The badge (purple neon "N" emblem + wordmark) sits in
// the middle of the 1536x1024 canvas; crop coordinates below are tuned for
// this exact logo. Runs automatically before every build via preBuild.
// ============================================================================
val genLauncherIcons = tasks.register("generateLauncherIcons") {
    doLast {
        val logoFile = rootProject.file("resources/logo.png")
        if (!logoFile.exists()) {
            logger.warn("generateLauncherIcons: khong thay resources/logo.png - giu icon hien co")
            return@doLast
        }
        val resDir = File(projectDir, "src/main/res")

        // Kich thuoc px cho tung density: launcher (co so 48) va foreground (co so 108)
        val densities = listOf(
            "mdpi" to (48 to 108),
            "hdpi" to (72 to 162),
            "xhdpi" to (96 to 216),
            "xxhdpi" to (144 to 324),
            "xxxhdpi" to (192 to 432)
        )
        val relOutputs = mutableListOf("drawable-nodpi/ic_logo.png")
        for ((dpi, _) in densities) {
            relOutputs += listOf(
                "mipmap-$dpi/ic_launcher.png",
                "mipmap-$dpi/ic_launcher_round.png",
                "mipmap-$dpi/ic_launcher_fg.png"
            )
        }
        // Bo qua neu moi file da ton tai va moi hon logo.png
        if (relOutputs.all { val f = File(resDir, it); f.exists() && f.lastModified() >= logoFile.lastModified() }) {
            logger.lifecycle("generateLauncherIcons: icons da moi nhat, bo qua")
            return@doLast
        }

        val logo = ImageIO.read(logoFile)
        // Cat vuong quanh tam huy hieu: 920x920 tai (752, 504)
        val side = 920
        val x0 = (752 - side / 2).coerceIn(0, logo.width - side)
        val y0 = (504 - side / 2).coerceIn(0, logo.height - side)
        val badge = logo.getSubimage(x0, y0, side, side)

        fun scaleTo(src: BufferedImage, size: Int): BufferedImage {
            val out = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
            val g = out.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.drawImage(src, 0, 0, size, size, null)
            g.dispose()
            return out
        }

        // Full-bleed: huy hieu tren nen dam #101014 (khong con khe trong suat o goc)
        fun fullBleed(src: BufferedImage, size: Int): BufferedImage {
            val out = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
            val g = out.createGraphics()
            g.color = Color(16, 16, 20)
            g.fillRect(0, 0, size, size)
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.drawImage(src, 0, 0, size, size, null)
            g.dispose()
            return out
        }

        // Tron: ve 4x roi thu nho de canh tron mem (antialias)
        fun roundCrop(src: BufferedImage, size: Int): BufferedImage {
            val hi = size * 4
            val hiImg = scaleTo(src, hi)
            val g = hiImg.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            // DstIn: giu anh (dst) noi co vong tron (src), phan con lai trong suot
            g.composite = AlphaComposite.DstIn
            g.color = Color.WHITE
            g.fill(Ellipse2D.Float(0f, 0f, hi - 1f, hi - 1f))
            g.dispose()
            return scaleTo(hiImg, size)
        }

        // Foreground cho adaptive icon: logo chiem 72/108 o giua, du ria trong suot
        fun adaptiveFg(src: BufferedImage, size: Int): BufferedImage {
            val out = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
            val g = out.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val inner = size * 72 / 108
            val off = (size - inner) / 2
            g.drawImage(src, off, off, inner, inner, null)
            g.dispose()
            return out
        }

        fun write(img: BufferedImage, rel: String) {
            val f = File(resDir, rel)
            f.parentFile.mkdirs()
            ImageIO.write(img, "png", f)
            logger.lifecycle("generated $rel")
        }

        for ((dpi, sizes) in densities) {
            val (launcherPx, fgPx) = sizes
            write(fullBleed(badge, launcherPx), "mipmap-$dpi/ic_launcher.png")
            write(roundCrop(badge, launcherPx), "mipmap-$dpi/ic_launcher_round.png")
            write(adaptiveFg(badge, fgPx), "mipmap-$dpi/ic_launcher_fg.png")
        }
        // Logo man hinh home
        write(scaleTo(badge, 512), "drawable-nodpi/ic_logo.png")
    }
}

tasks.named("preBuild") { dependsOn(genLauncherIcons) }
