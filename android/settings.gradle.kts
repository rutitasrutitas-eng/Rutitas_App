pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// Apply the targeted sdk-common metadata correction before any project
// configurations are resolved, including the detached configurations collected
// by GitHub's Dependency Submission task.
gradle.beforeProject {
    dependencies {
        components {
            withModule("com.android.tools:sdk-common") {
                allVariants {
                    withDependencies {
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
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "RutitasUTTT"
include(":app")
