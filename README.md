# FreshTrack — Perishable Grocery Inventory

IC 217 Data Structures project | Java 17 or newer | No database or internet required.

## Run the prototype

Run these commands from the repository root. To build the prototype from source, install JDK 17 or newer and check that `java -version`, `javac -version`, and `jar --version` work in your terminal.

After any of the options below starts the server, open [localhost:8080](http://localhost:8080). Keep the terminal open while using FreshTrack. Press Ctrl+C to stop it.

### Use the launch script

Windows PowerShell

```powershell
.\scripts\start.bat
```

macOS or Linux

```sh
sh scripts/start.sh
```

These scripts build `FreshTrack.jar` if it is missing. After pulling changes to Java files or assets, [run the build script](#build-and-test-from-source) again before starting.

### Run an existing JAR

If the project folder already contains a built `FreshTrack.jar`, run it with Java 17 or newer.

```sh
java -jar FreshTrack.jar
```

If port 8080 is busy, run `java -jar FreshTrack.jar 8081` and open [localhost:8081](http://localhost:8081).

### Run without a JAR

If the build stops with `'jar' is not recognized` after compilation, Windows could not find the packaging tool. The compiled app can still run from `build/classes`. Include `src` so Java can load the CSS, JavaScript, and icons.

Windows PowerShell

```powershell
java -cp "build\classes;src" app.FreshTrack
```

macOS or Linux

```sh
java -cp "build/classes:src" app.FreshTrack
```

If Java reports `Could not find or load main class app.FreshTrack`, compile the sources first. This PowerShell command sequence builds and starts the prototype with `javac` and `java` alone.

```powershell
New-Item -ItemType Directory -Force build\classes | Out-Null
$sources = Get-ChildItem -Path src -Recurse -Filter '*.java' -File | ForEach-Object { $_.FullName }
javac --release 17 -encoding UTF-8 -d build\classes $sources
if ($LASTEXITCODE -eq 0) {
    java -cp "build\classes;src" app.FreshTrack
}
```

To restore JAR packaging, add the full JDK’s `bin` directory to `PATH`. Open a new terminal, check `jar --version`, then run the build script again.

## Features
- Dashboard: nearest nonexpired batch, expiration date, quantity, shelf and upcoming expirations; expired batches are flagged separately.
- Inventory: add, search, filter, edit and remove batches. Select one of 30 predefined perishable products and a shelf in its section.
- Sections: Dairy (A), Meat & Poultry (B), Seafood (C), Fruits (D), Vegetables (E), Bakery (F); each has three shelves. Clicking a section opens its inventory.
- Min-Heap: the demo clock advances a day, week or calendar month at a time. Batches expiring on the demo date are highlighted, and earlier batches leave the animated tree and array. Open the live heap to insert or remove real inventory batches. Both views support peek and batch-ID search.
- Alerts: review expired batches and batches expiring today or within seven days. Expired means a date before today; dates are date-only, and today's date is still eligible for the upcoming list.
- Each product uses its section's reusable Lucide SVG icon. The six files are bundled with the JAR. See the [icon credits](src/assets/icons/CREDITS.md).

## Data and scope
The application uses one custom array-backed binary Min-Heap and a local JSON file (`data/inventory.json`). The first run generates 30 example batches with expiration dates relative to that computer's current date. Later runs load the saved file. Remove or rename the JSON file while the program is stopped to regenerate the demo inventory. Back up this file to keep inventory records. The application is a single-operator local demo; no authentication, real-time notifications, POS, cloud service, or database. Do not run multiple instances against the same data file. Estimated spoilage dates can be recorded separately from printed expiration dates. The application does not determine actual food safety.

## Demonstrate the data structure
Open **Min-Heap** and click **+1 day** until a batch is labeled **Expires today**. Advance again to watch it leave the demo tree and array. The effective date in the header applies to expiration counts, filters, and statuses throughout FreshTrack for the browser session. **Reset to today** restores the computer’s current date across the app. The clock leaves saved inventory intact.

1. Select **Open live heap** and note the root, date, shelf and internal array.
2. Insert an inventory batch with an earlier expiration date and a matching section shelf (e.g. Yogurt, A2). Use a unique ID such as DEMO-001. The root changes if the batch has the earliest date (ties use batch ID).
3. Search DEMO-001. The app shows the array index and number of nodes examined.
4. Peek minimum; no elements move.
5. Edit the batch expiration via Inventory, then return to the live heap to see its updated priority.
6. Remove the minimum using the confirmation page. The last node replaces the root and heapify-down restores order as needed.
7. Stop and restart the app; the latest inventory is restored.

A heap node is an inventory batch, not a product type or unit. Multiple batches of one product can have distinct dates and shelves. The heap includes expired stock until removed; the dashboard separately displays the nearest nonexpired batch. The heap is not globally sorted. The upcoming list is obtained by repeatedly extracting minimum from a copy without changing live inventory.

## Source and complexity
The source is separated into Java packages. Each screen implements the `ui.PageView` interface and shares the inventory service.

| Path | Responsibility |
| --- | --- |
| `src/app/FreshTrack.java` | Start the local HTTP server. |
| `src/app/RequestHandler.java` | HTTP routes, validation and demo date. |
| `src/app/WebAssets.java` | Load bundled CSS, scripts and icons. |
| `src/datastructure/MinHeap.java` | Reusable generic binary min-heap. |
| `src/model/Batch.java`, `src/model/Section.java` | Batch and grocery-section models. |
| `src/service/Inventory.java` | Inventory business rules and heap operations. |
| `src/storage/InventoryStore.java` | JSON persistence. |
| `src/ui/PageView.java` | Common screen interface. |
| `src/ui/views/DashboardView.java` | Dashboard. |
| `src/ui/views/InventoryView.java` | Inventory list and filters. |
| `src/ui/views/SectionsView.java` | Sections and shelves. |
| `src/ui/views/HeapView.java` | Demo clock, live heap, tree and array. |
| `src/ui/views/AlertsView.java` | Alerts. |
| `src/ui/components/` | Shared layout, HTML helpers and batch forms. |
| `src/assets/css/` | Nine stylesheets in their original cascade order; base, layout, dashboard, sections, inventory, forms, alerts, heap and responsive. Shared cards, badges and tables are reused across screens. |
| `src/assets/js/heap.js` | Demo clock animation. |
| `src/assets/icons/` | Bundled grocery icons and credits. |
| `tests/InventoryTest.java` | Automated heap and inventory tests. |
| `scripts/` | Build, launch and test scripts. |
| `data/inventory.json` | Generated local inventory; not committed. |
| `docs/` | Project documentation. |

The primary class for the IC 217 data structure demonstration is `datastructure.MinHeap`. The server entry point is `app.FreshTrack`.

Core heap operations: peek O(1), insert O(log n) amortized (array growth can take O(n)), extract minimum O(log n), arbitrary search O(n), remove/replace at a known index O(log n), bottom-up build O(n). Inventory edit/removal by ID first searches O(n); each mutation also saves all records in O(n) time. Ordered display uses a heap copy and extraction O(n log n); the heap itself uses O(n) storage. Date and batch ID define deterministic priority.

## Build and test from source
On Windows PowerShell:
```powershell
.\scripts\build.bat
.\scripts\test.bat
.\scripts\start.bat
```
On macOS/Linux:
```sh
sh scripts/build.sh
sh scripts/test.sh
sh scripts/start.sh
```
The test script rebuilds the program and compiles the separate test class. The build uses Java 17 target compatibility and packages all UI assets into the generated JAR. The JAR and compiled class files are generated locally rather than tracked, avoiding stale binaries. Automated testing previously passed 1,049 assertions; rerun the tests for the packaged source revision.
