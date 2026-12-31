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

    def test_catalog_changes_do_not_publish_client_installers(self):
        plan = select({".github/changes.py", ".github/test_changes.py", "docker-compose.yml",
                       "services/marketplace-service/pom.xml", "frontend/src/ProductLink.tsx"})
        self.assertTrue(plan["backend"] and plan["frontend"])
        self.assertFalse(plan["android"] or plan["windows"])
        self.assertFalse(select({".github/workflows/build.yml"})["android"])

    def test_explicit_run_builds_all_components(self):
        plan = select({".github/workflows/build.yml", ".github/release.sh"})
        self.assertEqual(len(plan["services"]), 9)
        self.assertTrue(all(plan.values()))

    def test_module_documentation_does_not_rebuild_images(self):
        docs = {"services/media-service/README.md", "service-dependencies/ai-api/README.md"}
        self.assertFalse(any(select(docs).values()))
        self.assertEqual(select(docs | {"services/auth-service/pom.xml"})["services"], ["auth-service"])
        self.assertEqual(select({"services/media-service/src/main/resources/README.md"})["services"],
                         ["media-service"])

    def test_clients(self):
        for path, target in [("clients/windows/build.ps1", "windows"), ("clients/android/settings.gradle", "android"),
                             ("frontend/src/api.ts", "frontend")]:
            result = select({path})
            self.assertEqual([k for k, v in result.items() if v], [target])
        self.assertFalse(any(select({"README.md", "TODO.md", "docs/build.py"}).values()))


if __name__ == "__main__":
    unittest.main()
