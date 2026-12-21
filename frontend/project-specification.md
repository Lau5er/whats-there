# Project Specification: "What's There?" (Pantry & Shopping List App)

## 1. Context & Rahmenbedingungen
* **Kurskontext:** Universitäts-Abschlussprojekt an der Universität West (Högskolan Väst) für die beiden Kurse:
  1. *C# Advanced* (Backend & API-Design)
  2. *Mobile Application Development II* (Android/Kotlin, Offline-First, moderne Architektur)
* **Projektname:** *What's There?*
* **Domäne:** Verwaltung von Vorratskammer ("Pantry") und Einkaufsliste (fokussierte Alternative zu Pantrist).
* **Kernanforderung:** Vollwertige Offline-Fähigkeit (Offline-First) mit Delta-Synchronisation, Enterprise-Authentifizierung und Barcode-gestützter Produkterfassung via Open Food Facts.

---

## 2. Technologie-Stack

### A. Frontend (Mobile Client)
* **Plattform / Sprache:** Android / Kotlin
* **UI:** Jetpack Compose
* **Lokale Datenbank:** Room DB (SQLite) mit StateFlow / Coroutines
* **Netzwerk:** Retrofit 2 + OkHttp (bewusste Entscheidung gegen Volley zugunsten nativer Coroutines und des Token-Refresh-Handlings)
* **Hardware-Zugriff:** Google ML Kit Barcode Scanning (lokale On-Device-Erkennung von EAN-Barcodes via Kamera)
* **Background-Sync:** Android Jetpack WorkManager
* **Sicherer Speicher:** EncryptedSharedPreferences (Jetpack Security Crypto 1.1.0)

### B. Backend (REST API)
* **Plattform / Sprache:** C# / .NET 8/10 ASP.NET Core Web API
* **ORM:** Entity Framework Core (EF Core) mit relationaler Datenbank (SQLite/PostgreSQL)
* **Authentifizierung:** JWT (JSON Web Tokens) + Refresh Tokens, Passwörter gehasht via `BCrypt.Net-Next`
* **Externe Schnittstellen:** `IHttpClientFactory` zur asynchronen Anbindung der Open Food Facts API (Proxy/Cache-Pattern)

---

## 3. Authentifizierungs- & Sicherheitskonzept (Enterprise Flow)

* **Dynamische Server-URL:** Die Android-App bietet beim Setup ein Eingabefeld für die Backend-URL (z. B. `http://10.0.2.2:5000` im Android-Emulator oder eine Server-IP).
* **Keine Klartext-Credentials:** Passwörter werden niemals in JSON-Dateien oder im Klartext gespeichert. Die Speicherung erfolgt in der EF-Core-Tabelle `Users` ausschließlich als BCrypt-Hash (`PasswordHash`).
* **Zwei-Token-Architektur:**
  * **Access Token (JWT):** Kurzlebig (~15 bis 60 Minuten), stateless (wird im Backend nicht persistiert, sondern nur per Signatur-Schlüssel `Jwt:Key` verifiziert).
  * **Refresh Token:** Langlebig (~30 Tage), kryptografischer Zufallsstring, wird in der Backend-DB (`RefreshTokens`-Tabelle) persistiert und dem User zugeordnet.
* **Silent Refresh in Android (OkHttp):**
  * `AuthInterceptor`: Hängt an reguläre Requests den Header `Authorization: Bearer <accessToken>` an.
  * `TokenAuthenticator` (OkHttp-Interface): Fängt HTTP `401 Unauthorized` automatisch ab, pausiert Folge-Requests, führt einen synchronen Refresh-Call an `POST /api/auth/refresh` mit dem Refresh Token durch, aktualisiert die Tokens lokal und wiederholt den fehlgeschlagenen Original-Request transparent für den User.

---

## 4. Offline-First & Synchronisations-Architektur

Es soll verhindert werden, dass gleichzeitige Änderungen auf dem Client und dem Backend einander blind überschreiben.

### A. Grundregeln der Datenhaltung
1. **Client-generierte UUIDs:** Neue Einträge erhalten lokal auf dem Smartphone sofort eine `UUID` (`Guid` in C#). Dadurch existiert kein ID-Mapping-Problem nach dem Sync.
2. **Soft Deletes:** Gelöschte Zeilen werden nicht mit `DELETE` entfernt, sondern erhalten `isDeleted = true` und einen UTC-Timestamp `deletedAt`. Nur so erfährt die Gegenseite von Löschungen.
3. **UTC-Timestamps & Versioning:** Jedes Model besitzt ein Feld `updatedAt` (UTC) und optional eine inkrementierende `version: Long`.
4. **Synchronisationsstatus lokal:** Room-Tabellen besitzen ein internes Flag `isSynced: Boolean` (bzw. tracking geänderter IDs).

### B. Delta-Sync Protokoll (`POST /api/sync`)
* **Client Request:** 
  * Sendet `lastSyncTimestamp` (wann zuletzt synchronisiert wurde).
  * Sendet Listen aller lokal seitdem veränderten/erstellten/gelöschten Entitäten (`dirtyRecords`).
* **Server Processing:**
  * Wendet Änderungen an.
  * **Mengenänderungen (Quantity):** Werden bevorzugt als Delta (additiv) berechnet, um Zählkonflikte bei Vorrat und Einkaufsliste zu minimieren.
  * **Attributänderungen:** Field-Level-Merge; bei echten Attribut-Kollisionen gewinnt die neuere UTC-Änderung (Last-Write-Wins auf Feldebene).
* **Server Response:**
  * Sendet `newSyncTimestamp` (Serverzeit).
  * Sendet alle Datensätze, die auf dem Server seit `lastSyncTimestamp` geändert oder hinzugefügt wurden.

---

## 5. Produktdaten & Open Food Facts (Proxy-Pattern)

1. Client scannt Barcode via ML Kit.
2. Client sucht zuerst in der lokalen Room-DB.
3. Falls nicht vorhanden: Client fragt das eigene Backend: `GET /api/products/{barcode}`.
4. **Backend fungiert als Cache/Proxy:**
   * Backend prüft eigene DB (`Products`).
   * Falls nicht vorhanden: Backend ruft `https://world.openfoodfacts.org/api/v2/product/{barcode}.json` ab.
   * Backend extrahiert Name, Marke und Bild-URL, speichert das Produkt in der eigenen Datenbank und liefert es an den Client zurück.
   * *Vorteil:* Spart Bandbreite, entlastet die Fremd-API, funktioniert zentralisiert für alle App-Nutzer.

---

## 6. Datenmodelle (Grundstruktur)

### Entitäten (sowohl in C# EF Core als auch in Kotlin Room abgebildet):
* **User** (nur Backend): `Id` (Guid), `Username`, `PasswordHash`, `CreatedAt`.
* **RefreshToken** (nur Backend): `Id`, `UserId`, `Token`, `ExpiresAt`, `IsRevoked`.
* **Product** (Katalog): `Barcode` (PK / String), `Name`, `Brand`, `ImageUrl`.
* **Store** (Filiale): `Id` (Guid), `Name`, `Latitude`, `Longitude`, `RadiusMeters`, `BrandColor`, `LogoUrl`, `CreatedAt`.
* **PantryItem**: `Id` (Guid, PK), `UserId` (Guid), `Barcode` (String), `CustomName` (String?), `Quantity` (Int), `ExpiryDate` (DateTime?), `UpdatedAt` (DateTime/Instant), `IsDeleted` (Bool), `Version` (Long), `StoreId` (Guid?), `IsGeneric` (Bool).
* **ShoppingListItem**: `Id` (Guid, PK), `UserId` (Guid), `Barcode` (String?), `Name` (String), `Quantity` (Int), `IsBought` (Bool), `UpdatedAt` (DateTime/Instant), `IsDeleted` (Bool), `StoreId` (Guid?), `IsGeneric` (Bool).

---

## 7. Personas

### Anna, 28 — Busy Professional
**Context:** Works long hours, shops at multiple supermarkets (Lidl, REWE, Edeka) on her way home. Uses public transport, often has poor connectivity in subway stations and store basements.
**Goals:**
- Quickly check what's in her pantry while standing in a store aisle
- Add items to her shopping list without waiting for network
- Scan barcodes to avoid typing product names
**Frustrations:**
- Apps that require internet to show her own data
- Manually entering products she already scanned before
- Forgetting items because she couldn't add them in the moment

### Markus, 35 — Family Father
**Context:** Does weekly grocery runs for a family of four. Plans meals ahead, shops at different stores for different categories (discount store for basics, bakery for bread, supermarket for fresh produce).
**Goals:**
- See only items available at the store he's currently in
- Keep a running pantry inventory with expiry dates to reduce waste
- Move bought items to pantry with one tap after checkout
**Frustrations:**
- Shopping lists cluttered with items not sold at the current store
- Duplicate entries when the same product exists under different names
- No overview of what's expiring soon in the pantry

---

## 8. User Stories

### 1. Offline Pantry Access
**As Anna**, I want to view and search my pantry offline, so that I can check what I have while standing in a store basement with no signal.

### 2. Offline Shopping List Management
**As Anna**, I want to add, edit, and check off shopping items offline, so that I can build my list during my commute without relying on connectivity.

### 3. Barcode-Based Product Entry
**As Anna**, I want to scan a product's barcode to instantly add it to my pantry or shopping list, so that I don't have to type names.

### 4. Store-Aware Shopping List
**As Markus**, I want my shopping list to automatically show only items available at the store I'm currently in, so that I don't waste time looking for products that aren't sold there.

### 5. Generic vs. Store-Specific Items
**As Markus**, I want to mark items as "generic" (available everywhere) or assign them to specific stores, so that my list adapts to where I shop.

### 6. One-Tap Checkout to Pantry
**As Markus**, I want to move checked-off shopping items to my pantry so that my inventory stays accurate without double entry.

### 7. Expiry Tracking & Waste Reduction
**As Markus**, I want to see which pantry items are expiring soon, so that I can plan meals around them and reduce food waste.

### 8. Smart Item Ordering
**As Markus**, I want checked-off items at a store to appear in that order on future visits, so that my list matches the store layout and I shop faster.

### 9. Seamless Background Sync
**As Anna**, I want my changes to sync automatically when I'm back online, so that my data is consistent across devices without manual effort.

### 10. Server Configuration (Technical Enabler)
**As a user**, I want to configure my personal backend server once during setup, so that the app knows where to sync my data.

---

## 9. Wireframes (Low-Fidelity, Greyscale)

### Figure 1: Server Connection Screen
```
+----------------------------------+
|       What's There?              |
|                                  |
|  Enter your server URL:          |
|  +----------------------------+  |
|  | http://10.0.2.2:5114       |  |
|  +----------------------------+  |
|                                  |
|  [ Connect ]                     |
|                                  |
|  (Health check runs automatically)|
+----------------------------------+
```

### Figure 2: Login Screen
```
+----------------------------------+
|       What's There?              |
|                                  |
|  +----------------------------+  |
|  | Username                   |  |
|  +----------------------------+  |
|                                  |
|  +----------------------------+  |
|  | Password                   |  |
|  +----------------------------+  |
|                                  |
|  [ Log in ]                      |
|                                  |
|  [ Change server ]               |
+----------------------------------+
```

### Figure 3: Pantry View
```
+----------------------------------+
| What's There?          [Search]  |
|----------------------------------|
| [Search bar: "Type to filter"]   |
|----------------------------------|
| [+ Add Product]                  |
|                                  |
|  ┌────────────────────────────┐  |
|  │ Milk, 3.5% fat       2L    │  |
|  │ Expires: 2026-10-25        │  |
|  └────────────────────────────┘  |
|  ┌────────────────────────────┐  |
|  │ Lidl Salt Sticks       200g│  |
|  │ Store: Lidl                │  |
|  └────────────────────────────┘  |
|  ┌────────────────────────────┐  |
|  │ Eggs (Generic)          10 │  |
|  │ Expires: 2026-10-30        │  |
|  └────────────────────────────┘  |
+----------------------------------+
```

### Figure 4: Shopping List Screen
```
+----------------------------------+
| Shop at Lidl           [Filter]  |
|----------------------------------|
| [Search bar]                     |
|----------------------------------|
| 4 items                          |
|                                  |
| ☐ Milk, 3.5% fat        [Lidl €1.29]  |
| ☐ Bread, whole grain     [Generic]    |
| ☑ Salt sticks            [Lidl €0.89]  |
| ☐ Eggs                   [Generic]     |
|----------------------------------|
| [+ Add]      [Pantry]      [All Items]  |
+----------------------------------+
```

### Figure 5: Barcode Scan Screen
```
+----------------------------------+
|        Scan Barcode              |
|                                  |
|   ┌────────────────────────┐     |
|   │                        │     |
|   │      [Camera View]     │     |
|   │                        │     |
|   └────────────────────────┘     |
|                                  |
|  [ Add to Pantry ]      Primary  |
|                                  |
|  [ Add to Shopping List ] Secondary|
+----------------------------------+
```

---

## 10. Mockup (High-Fidelity)
Figure 6 shows the visual design with:
- Primary action color: Turquoise (#00BCD4)
- Store tags in brand colors (Lidl blue/red, REWE red, Edeka yellow/red)
- Typography: Roboto Medium for headlines, Regular for body
- 8dp rounded cards with subtle elevation
- Light theme with off-white background

---

## 11. Implementation Status (Mapping Spec → Code)

| Spec Feature | Implementation | Key Files |
|--------------|----------------|-----------|
| **Offline Pantry Access** | ✅ Done | `PantryScreen`, `PantryRepository.observeItems()` (Room Flow) |
| **Offline Shopping List** | ✅ Done | `ShoppingListScreen`, `ShoppingListRepository.observeItems()` |
| **Barcode Scanning (ML Kit)** | ✅ Done | `ScanScreen`, `BarcodeAnalyzer` (CameraX + ML Kit) |
| **Store-Aware Shopping List** | ✅ Done | `ShoppingListItemDao.observeActiveForStore(storeId)` filters `storeId` + `isGeneric` |
| **Generic vs Store-Specific Items** | ✅ Done | Entities have `storeId` + `isGeneric`; UI shows store badges |
| **One-Tap Checkout → Pantry** | ✅ Done | `SyncRepository.moveToPantry()` + `SyncApi.moveToPantry()` + backend `POST /api/sync/move-to-pantry` |
| **Expiry Tracking** | ✅ Done | `PantryItemEntity.expiryDate`, `AddPantryItemDialog` with date picker |
| **Smart Item Ordering** | ❌ Not done | No store-layout ordering logic; items ordered by `updatedAt` only |
| **Seamless Background Sync** | ✅ Done | `SyncWorker` (WorkManager 15min periodic + manual + expedited) + `SyncRepository` delta-sync with LWW |
| **Server Configuration** | ✅ Done | `ServerConnectionScreen` + `SessionStore.serverUrl` + health check |
| **Auth (JWT + Refresh)** | ✅ Done | `AuthRepository` + `TokenAuthenticator` + `AuthInterceptor` (silent refresh) |

---

## 12. Architecture Overview

### Frontend Module Structure
```
app/src/main/java/de/lau5er/whatsthere/
├── data/
│   ├── local/           # Room Entities, DAOs, Database
│   ├── ProductRepository.kt
│   ├── ShoppingListRepository.kt
│   └── SyncRepository.kt
├── network/
│   ├── ApiFactory.kt
│   ├── AuthApi.kt, SyncApi.kt, ProductApi.kt, HealthApi.kt
│   ├── AuthInterceptor.kt, TokenAuthenticator.kt
│   ├── AuthRepository.kt
│   ├── SessionStore.kt
│   └── dto/             # DTOs for API communication
├── sync/
│   ├── SyncWorker.kt
│   └── SyncScheduler.kt
├── ui/
│   ├── shopping/        # ShoppingListScreen, ShoppingListViewModel, AddItemDialog
│   ├── pantry/          # PantryScreen, PantryViewModel, AddPantryItemDialog
│   ├── scan/            # ScanScreen, BarcodeAnalyzer
│   └── onboarding/      # LoginScreen, ServerConnectionScreen
└── MainActivity.kt      # Navigation, DI setup
```

### Backend Controller Structure
```
Controllers/
├── AuthController.cs    # login, register, refresh, logout
├── SyncController.cs    # sync, move-to-pantry
├── ProductController.cs # GET /api/products/{barcode} (OFB proxy)
└── HealthController.cs  # GET /api/health
```

---

## 13. API Endpoints Summary

| Method | Endpoint | Auth | Description |
|--------|----------|------|-------------|
| POST | `/api/auth/login` | Anonymous | Returns access + refresh token |
| POST | `/api/auth/register` | Anonymous | Creates user, returns tokens |
| POST | `/api/auth/refresh` | Anonymous | Rotates refresh token, returns new pair |
| POST | `/api/auth/logout` | Anonymous | Revokes refresh token |
| POST | `/api/sync` | JWT | Delta sync (send dirty, receive changes) |
| POST | `/api/sync/move-to-pantry` | JWT | Move bought item to pantry with expiry |
| GET | `/api/products/{barcode}` | Anonymous | Product lookup (cache + OFB fallback) |
| GET | `/api/health` | Anonymous | Health check for server config |

---

## 14. AI Usage Declaration (AIAS Level 3)

This project specification was authored by the student. AI tools were used exclusively for editorial and formatting assistance, not for generating substantive content.

### Permitted AI Usage (Level 3: Collaboration)

| Activity | AI Role | Student Responsibility |
|----------|---------|------------------------|
| Rephrasing user stories into standard "As a..., I want..., so that..." format | Suggested wording alternatives | Selected, adapted, and validated each story against personas |
| Structuring markdown tables (personas, user stories) | Formatted raw content into tables | Provided all content; verified accuracy |
| Generating ASCII wireframes from textual descriptions | Converted descriptions to ASCII layouts | Wrote all descriptions; adjusted layouts for clarity |
| Grammar, clarity, and flow improvements | Suggested edits | Accepted/rejected each change; maintained meaning |
| Document structure formatting | Applied consistent headings, spacing | Defined structure and section organization |

### Prohibited AI Usage (Not Done)
- ❌ Generating original personas, user stories, or requirements
- ❌ Creating design concepts or architectural decisions
- ❌ Writing code or technical implementation details
- ❌ Copy-pasting AI output without review

### Tools & Prompts
**Tools:** GitHub Copilot (VS Code), LLM chat assistant  
**Prompts used (representative):**
- "Rephrase this user story in standard 'As a [persona], I want [goal], so that [benefit]' format"
- "Format this persona description as a markdown table with Context, Goals, Frustrations columns"
- "Create ASCII wireframe from this screen description"
- "Improve clarity and flow of this paragraph"
- "Format this document with consistent heading levels"

### Reflection
AI accelerated formatting and phrasing tasks (estimated 30% time savings on documentation). All substantive decisions—persona details, user story goals, wireframe content, technical architecture—were made by the student. AI output was critically reviewed for accuracy, consistency with the project vision, and alignment with course requirements before inclusion.