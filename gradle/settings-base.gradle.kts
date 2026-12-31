pluginManagement {
    repositories {
        mavenLocal {
            content {
                includeGroup("art.galushko.openapi.testgen")
                includeGroup("art.galushko.openapi-test-generator")
                // Lets a deregex version be used before it is on Maven Central
                includeGroup("art.galushko.deregex")
            }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenLocal {
            content {
                includeGroup("art.galushko.openapi.testgen")
                // Lets a deregex version be used before it is on Maven Central
                includeGroup("art.galushko.deregex")
            }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

buildCache {
    local {
        isEnabled = true
        // Keep cache data inside the project to ensure it's local-only to this repo
        directory = File(rootDir, ".gradle/build-cache")
    }
    remote(HttpBuildCache::class) {
        isEnabled = false
    }
}
