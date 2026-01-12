rootProject.name = "Message"

include("api")
include("stable")
if (providers.gradleProperty("enableBeta").getOrElse("false").toBoolean()) {
    include("beta")
}
include("app")