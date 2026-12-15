from pathlib import Path
p=Path("app/src/main/java/com/archimede/drivenav")
for name in ("MainActivity.kt","ActiveJourneyController.kt"):
    content=(p/name).read_text()
    for forbidden in ("com.archimede.driveroad","SharedRoadProbe","centralRoadLimits(","sharedRoadTest(","rememberFreeDriveLimit(","rememberCameraCandidates(","OpenDocumentTree","ActivityResultContracts.OpenDocument","Importa ZIP","Cambia cartella","Apri DriveRoad"):
        assert forbidden not in content, (name,forbidden)
manifest=Path("app/src/main/AndroidManifest.xml").read_text()
assert "com.archimede.driveroad" not in manifest
print("PASS: standalone UI, journey wiring and package visibility")
