buildscript {
    dependencies {
        // Resolve AGP from the root buildscript classpath so its transitive
        // dependencies share the security constraints declared below.
        classpath("com.android.tools.build:gradle:9.4.1")
        constraints {
            classpath("org.bouncycastle:bcprov-jdk18on:1.87") {
                version { strictly("1.87") }
                because("Keep plugin classpaths on the patched Bouncy Castle release")
            }
            classpath("org.bouncycastle:bcpkix-jdk18on:1.87") {
                version { strictly("1.87") }
                because("Keep plugin classpaths on the patched Bouncy Castle release")
            }
            classpath("org.bouncycastle:bcutil-jdk18on:1.87") {
                version { strictly("1.87") }
                because("Keep plugin classpaths on the patched Bouncy Castle release")
            }
        }
        components {
            withModule("com.android.tools:sdk-common") {
                allVariants {
                    withDependencies {
                        // sdk-common 32.4.1's POM requests vulnerable Bouncy Castle
                        // 1.80.2. Replace only those two stale metadata edges with
                        // the aligned patched release so resolved graphs and SBOMs
                        // agree; do not exclude these dependencies.
                        removeAll {
                            it.group == "org.bouncycastle" &&
                                it.name in setOf("bcpkix-jdk18on", "bcprov-jdk18on")
                        }
                        add("org.bouncycastle:bcpkix-jdk18on:1.87")
                        add("org.bouncycastle:bcprov-jdk18on:1.87")
                    }
                }
            }
        }
    }
    // Security updates apply only to the Gradle plugin classpath. These targeted
    // versions do not force or replace application/runtime dependencies.
    configurations.classpath {
        resolutionStrategy.eachDependency {
            when ("${requested.group}:${requested.name}") {
                "org.bouncycastle:bcprov-jdk18on",
                "org.bouncycastle:bcpkix-jdk18on",
                "org.bouncycastle:bcutil-jdk18on" -> useVersion("1.87")
                "com.google.guava:guava" -> useVersion("33.7.2-jre")
                "org.bitbucket.b_c:jose4j" -> useVersion("0.9.6")
                "org.jdom:jdom2" -> useVersion("2.0.6.1")
            }
        }
    }
}
plugins {
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("com.google.dagger.hilt.android") version "2.61" apply false
    id("com.google.devtools.ksp") version "2.3.15" apply false
    // SBOM CycloneDX (version fijada; ANDROID-071.17).
    id("org.cyclonedx.bom") version "3.6.1" apply false
}
