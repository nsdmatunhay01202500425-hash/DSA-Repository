@echo off
setlocal
cd /d "%~dp0.."
if exist build\classes rmdir /s /q build\classes
if exist build\classes exit /b 1
mkdir build\classes
if errorlevel 1 exit /b 1
javac --release 17 -encoding UTF-8 -d build\classes ^
    src\app\FreshTrack.java ^
    src\app\RequestHandler.java ^
    src\app\WebAssets.java ^
    src\datastructure\MinHeap.java ^
    src\model\Batch.java ^
    src\model\Section.java ^
    src\service\Inventory.java ^
    src\storage\InventoryStore.java ^
    src\ui\PageView.java ^
    src\ui\components\BatchForms.java ^
    src\ui\components\PageLayout.java ^
    src\ui\components\UiComponents.java ^
    src\ui\views\AlertsView.java ^
    src\ui\views\DashboardView.java ^
    src\ui\views\HeapView.java ^
    src\ui\views\InventoryView.java ^
    src\ui\views\SectionsView.java
if errorlevel 1 exit /b 1
jar --create --file FreshTrack.jar --main-class app.FreshTrack -C build\classes . -C src assets
if errorlevel 1 exit /b 1
echo FreshTrack.jar built successfully.
