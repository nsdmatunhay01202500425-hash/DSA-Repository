@echo off
cd /d "%~dp0"
if not exist build mkdir build
javac --release 17 -encoding UTF-8 -d build src\AlertsView.java src\BatchForms.java src\DashboardView.java src\FreshTrack.java src\HeapView.java src\Inventory.java src\InventoryStore.java src\InventoryTest.java src\InventoryView.java src\MinHeap.java src\PageLayout.java src\PageView.java src\RequestHandler.java src\SectionsView.java src\UiComponents.java src\WebAssets.java
if errorlevel 1 exit /b 1
jar --create --file FreshTrack.jar --main-class FreshTrack -C build . -C src assets
