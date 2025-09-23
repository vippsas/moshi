import com.diffplug.gradle.spotless.JavaExtension
import com.google.devtools.ksp.gradle.KspTaskJvm
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.gradle.api.publish.PublishingExtension
import org.jetbrains.dokka.gradle.DokkaTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinProjectExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.net.URI

buildscript {
  dependencies {
    val kotlinVersion =
      System.getenv("MOSHI_KOTLIN_VERSION")
        ?: libs.versions.kotlin.get()
    val kspVersion =
      System.getenv("MOSHI_KSP_VERSION")
        ?: libs.versions.ksp.get()
    classpath(kotlin("gradle-plugin", version = kotlinVersion))
    classpath("com.google.devtools.ksp:symbol-processing-gradle-plugin:$kspVersion")
  }
}

plugins {
  alias(libs.plugins.mavenPublish) apply false
  alias(libs.plugins.dokka) apply false
  alias(libs.plugins.spotless)
  alias(libs.plugins.japicmp) apply false
  alias(libs.plugins.ksp) apply false
}

allprojects {
  group = "io.github.vippsas"
  version = "2.0.0-vippsas-nested-enum-fix-1"

  repositories {
    mavenCentral()
  }
}

spotless {
  format("misc") {
    target("*.md", ".gitignore")
    trimTrailingWhitespace()
    leadingTabsToSpaces(2)
    endWithNewline()
  }
  val configureCommonJavaFormat: JavaExtension.() -> Unit = {
    googleJavaFormat(libs.googleJavaFormat.get().version)
  }
  java {
    configureCommonJavaFormat()
    target("**/*.java")
    targetExclude("**/build/**")
  }
  kotlin {
    ktlint(libs.ktlint.get().version).editorConfigOverride(
      mapOf(
        "ktlint_standard_filename" to "disabled",
        // Making something an expression body should be a choice around readability.
        "ktlint_standard_function-expression-body" to "disabled",
      ),
    )
    target("**/*.kt")
    trimTrailingWhitespace()
    endWithNewline()
    targetExclude("**/Dependencies.kt", "**/build/**")
  }
  kotlinGradle {
    ktlint(libs.ktlint.get().version)
    target("**/*.gradle.kts")
    trimTrailingWhitespace()
    endWithNewline()
  }
}

subprojects {
  // Apply with "java" instead of just "java-library" so kotlin projects get it too
  pluginManager.withPlugin("java") {
    configure<JavaPluginExtension> {
      toolchain {
        languageVersion.set(libs.versions.jdk.map(JavaLanguageVersion::of))
      }
    }
    if (project.name != "records-tests") {
      tasks.withType<JavaCompile>().configureEach {
        options.release.set(8)
      }
    }
  }

  pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
    tasks.withType<KotlinCompile>().configureEach {
      val isKsp1Task = this is KspTaskJvm
      compilerOptions {
        progressiveMode.set(!isKsp1Task)
        jvmTarget.set(JvmTarget.fromTarget(libs.versions.jvmTarget.get()))
      }
    }

    configure<KotlinProjectExtension> {
      if (project.name != "examples") {
        explicitApi()
      }
    }
  }
}

allprojects {
  tasks.withType<DokkaTask>().configureEach {
    dokkaSourceSets.configureEach {
      reportUndocumented.set(false)
      skipDeprecated.set(true)
      jdkVersion.set(8)
      perPackageOption {
        matchingRegex.set("com\\.squareup.moshi\\.internal.*")
        suppress.set(true)
      }
    }
    if (name == "dokkaHtml") {
      outputDirectory.set(rootDir.resolve("docs/1.x"))
      dokkaSourceSets.configureEach {
        skipDeprecated.set(true)
        externalDocumentationLink {
          url.set(URI("https://square.github.io/okio/2.x/okio/").toURL())
        }
      }
    }
  }

  plugins.withId("com.vanniktech.maven.publish.base") {
    configure<MavenPublishBaseExtension> {
      coordinates(groupId = "com.vipps.moshi", artifactId = project.name, version = project.version.toString())
      // Publish to GitHub Packages instead of Maven Central
      // publishToMavenCentral(automaticRelease = true)
      // signAllPublications()
      pom {
        description.set("A modern JSON API for Android and Java (Vipps fork with nested enum fix)")
        name.set(project.name)
        url.set("https://github.com/vippsas/moshi/")
        licenses {
          license {
            name.set("The Apache Software License, Version 2.0")
            url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
            distribution.set("repo")
          }
        }
        scm {
          url.set("https://github.com/vippsas/moshi/")
          connection.set("scm:git:git://github.com/vippsas/moshi.git")
          developerConnection.set("scm:git:ssh://git@github.com/vippsas/moshi.git")
        }
        developers {
          developer {
            id.set("vipps")
            name.set("Vipps AS")
          }
        }
      }
    }
  }

  // Configure GitHub Packages publishing
  plugins.withId("maven-publish") {
    configure<PublishingExtension> {
      repositories {
        maven {
          name = "GitHubPackages"
          url = uri("https://maven.pkg.github.com/vippsas/moshi")
          credentials {
            username = project.findProperty("gpr.user") as String? ?: System.getenv("USERNAME")
            password = project.findProperty("gpr.key") as String? ?: System.getenv("TOKEN")
          }
        }
      }
    }
  }
}
