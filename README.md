# FreshTrack — Perishable Grocery Inventory

IC 217 Data Structures project | Java 17 or newer | No database or internet required.

## Run on Windows
1. Install Java 17 or newer (a JDK is recommended). Open Command Prompt and run `java -version` to check.
2. Extract the ZIP to a folder. Do not run the application from inside the ZIP.
3. Run `build.bat` with a JDK, then double-click `start.bat` (or run `java -jar FreshTrack.jar`).
4. Open http://localhost:8080 in your browser. Leave the terminal open while using the application.
5. Press Ctrl+C in the terminal to stop the application. Inventory is automatically saved.

If port 8080 is already in use, run `java -jar FreshTrack.jar 8081` and visit http://localhost:8081.
On macOS/Linux: run `sh start.sh` or `java -jar FreshTrack.jar` in the extracted folder.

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
Each screen implements the `PageView` interface and shares one inventory instance.

| File | Responsibility |
| --- | --- |
| `FreshTrack.java` | Start the server. |
| `RequestHandler.java` | HTTP routes, validation and demo date. |
| `Inventory.java` | Batch/section models and inventory operations. |
| `MinHeap.java` | Reusable generic binary min-heap. |
| `InventoryStore.java` | JSON persistence. |
| `DashboardView.java` | Dashboard. |
| `InventoryView.java` | Inventory screen. |
| `SectionsView.java` | Sections and shelves. |
| `AlertsView.java` | Alerts. |
| `HeapView.java` | Demo clock, live heap, tree and array. |
| `PageView.java` | Shared screen interface. |
| `PageLayout.java` | Sidebar, navigation and header. |
| `UiComponents.java` | Shared HTML components. |
| `BatchForms.java` | Add/edit forms and removal confirmation. |
| `WebAssets.java` | Asset loading. |
| `assets/style.css` | UI styles. |
| `assets/heap.js` | Demo animation. |
| `InventoryTest.java` | Automated tests. |

All these files are under `src/`.

Core heap operations: peek O(1), insert O(log n) amortized (array growth can take O(n)), extract minimum O(log n), arbitrary search O(n), remove/replace at a known index O(log n), bottom-up build O(n). Inventory edit/removal by ID first searches O(n); each mutation also saves all records in O(n) time. Ordered display uses a heap copy and extraction O(n log n); the heap itself uses O(n) storage. Date and batch ID define deterministic priority.

## Build and test from source
Windows: run `build.bat` then `test.bat`. macOS/Linux: run `sh build.sh` then `sh test.sh`.
Manual commands in the project directory:
```
mkdir build
javac --release 17 -encoding UTF-8 -d build src/*.java
java -cp build InventoryTest
jar --create --file FreshTrack.jar --main-class FreshTrack -C build . -C src assets
```
Use the scripts on Windows rather than relying on shell wildcard expansion. The earlier application passed 1,049 automated assertions and HTTP operation checks. Rebuild and rerun tests after the source refactoring.
