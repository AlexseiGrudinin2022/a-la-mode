"""Run from the root with python .github/test_changes.py."""
import unittest
from changes import select


class Components(unittest.TestCase):
    def test_java(self):
        for path in ("pom.xml", "Dockerfile", ".dockerignore", "service-dependencies/service-parent/pom.xml",
                     "service-dependencies/build-rules/checkstyle.xml", "service-dependencies/http-api/src/Model.java"):
            self.assertEqual(len(select({path})["services"]), 9, path)
        self.assertEqual(select({"services/media-service/pom.xml"})["services"], ["media-service"])
        self.assertEqual(select({"service-dependencies/ai-api/src/main/resources/openapi.json"})["services"],
                         ["ai-service", "media-service", "shopping-service"])
        self.assertEqual(select({"service-dependencies/image-core/src/File.java"})["services"],
                         ["ai-service", "media-service"])
        self.assertEqual(len(select({"service-dependencies/security-starter/pom.xml"})["services"]), 9)

    def test_marketplace(self):
        self.assertEqual(select({"services/marketplace-service/pom.xml"})["services"], ["marketplace-service"])
        self.assertIn("marketplace-service", select({"service-dependencies/shopping-api/pom.xml"})["services"])

    def test_clients(self):
        for path, target in [("clients/windows/build.ps1", "windows"), ("clients/android/settings.gradle", "android"),
                             ("frontend/src/api.ts", "frontend")]:
            result = select({path})
            self.assertEqual([k for k, v in result.items() if v], [target])
        self.assertFalse(any(select({"README.md", "TODO.md", "docs/build.py"}).values()))


if __name__ == "__main__":
    unittest.main()
