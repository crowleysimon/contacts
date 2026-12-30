# Contacts Favourites (Speed Dial) & All Tabs Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add two home tabs (`Favourites` and `All`) to Contacts, defaulting to `Favourites` as a `1–9` numpad speed dial while dropping `1–9` chips on `All` so digits `0–9` on `All` jump straight into T9 Search.

**Architecture:** Introduce a `HomeTab` enum (`Favourites`, `All`) owned by `HomeScreen` via `rememberSaveable` (preserving active tab and per-tab focused row across navigation and recreation) and rendered with `family-ui`'s `HomeTabs`. Keep `Favourites` filtered to starred contacts with `1–9` shortcuts enabled, make `All` purely alphabetical without `1–9` chips, and install a `ContactsViewModel` digit-search callback via `AppController.setDigitHandler` while `All` is active so pressing `0–9` launches `Screen.Search` seeded with that digit.

**Tech Stack:** Kotlin, Jetpack Compose, `family-ui` (`HomeTabs`, `DpadList`, `FocusableRow`, `EmptyState`, `HintBar`, `ScreenHeader`), Hilt, Robolectric + Compose UI Test (`:app:testDebugUnitTest`), Android Lint (`:app:lintDebug`).

**Spec:** User direction from design review (`Contacts` drops `1–9` chips on the full list, adds `Favourites` / `All` tabs, and defaults to `Favourites` speed dial) + canonical suite contract in `../family/guidelines.md` (§1, §4, §5, §6).

## Global Constraints

- Design for `270×360 dp` portrait Doov R77 Pro first; every action must be reachable with hardware keys (`../family/guidelines.md` §0–§1).
- Hardware key map on Contacts Home stays unchanged: `Call` = New contact (when writable), `*` = Actions for focused contact, `#` = Search, `←`/`→` = switch tabs (`HomeTabs` never takes D-pad focus).
- Never auto-navigate away from an empty state (`../family/guidelines.md` §1): always start on `HomeTab.Favourites` deterministically and guide the user with `EmptyState` copy.
- Key `DpadList` rows by tab + contact ID (`"${activeTab.name}:${contact.id}"`) so swapping tabs never animates the old focus ring off while the new one animates in (`../family/guidelines.md` §4).
- Every user-facing string lives in `app/src/main/res/values/strings.xml`, with `<plurals>` for counts (`../family/guidelines.md` §5).
- Verification gate is two **separate** Gradle invocations — `./gradlew :app:testDebugUnitTest --console=plain` then `./gradlew :app:lintDebug --console=plain` — never co-run (`../family/guidelines.md` §6).

## Review Focus

1. **Empty `Favourites` tab when contacts exist in `All`:** `DpadList` is not composed when `favourites` is empty, so if `Left`/`Right` key handling lived only inside `DpadList.onHorizontal`, the user would be trapped on an empty `Favourites` screen unable to reach `All`. Root/empty focus handling must switch tabs on `DPAD_LEFT`/`DPAD_RIGHT` even when the list is empty (covered in Task 3 & Task 4).
2. **Digit key leakage across tab switches and screens:** Installing `controller.setDigitHandler` on the `All` tab must clear immediately when switching back to `Favourites` (so `1–9` reach `DpadList` speed-dial shortcuts) and on dispose (so `Detail`/`Actions` keep their own `1–9` shortcuts). Held digits must fire only once (`repeatCount == 0` is already enforced in `MainActivity.dispatchKeyEvent`, verified in Task 4).
3. **Unstarring the last favourite or deleting the focused contact:** When `favourites` shrinks (including to empty) while focused on a higher index, per-tab selection must coerce cleanly without crashing, and `*` must become inert once the visible list is empty (covered in Task 3 & Task 4).
4. **Creating a new (unstarred) contact from `Favourites` via `Call`:** Saving a new contact returns to `Home`; the app must stay stable on `Favourites` without index corruption, and switching to `All` must show the newly created contact in alphabetical order (covered in Task 4).
5. **Read-only permission state + empty `Favourites`:** When `WRITE_CONTACTS` is denied, empty `Favourites` copy must not promise starring via Actions if write is blocked or must stay accurate while keeping `←`/`→` to `All` and `#` Search working (covered in Task 3).

---

### Task 1: Pure Alphabetical Ordering & Tab Slicing Helpers

**Files:**
- Modify: `app/src/main/java/com/crowleysimon/contacts/data/ContactSort.kt`
- Modify: `app/src/main/java/com/crowleysimon/contacts/ui/ContactsViewModel.kt`
- Test: `app/src/test/java/com/crowleysimon/contacts/data/ContactSortTest.kt`

**Interfaces:**
- Consumes: `ContactSummary`, `ContactSort.sortKey(name: String): String`
- Produces:
  - `ContactSort.compareAlphabetical(a: ContactSummary, b: ContactSummary): Int`
  - `ContactSort.sortedAlphabetical(contacts: List<ContactSummary>): List<ContactSummary>`
  - `ContactsUiState.favourites: List<ContactSummary>` (starred contacts, alphabetical)
  - `ContactsUiState.allAlphabetical: List<ContactSummary>` (all contacts, purely alphabetical — favourites do not pin to the top of `All` now that `Favourites` has its own tab)

- [ ] **Step 1: Write failing unit tests in `ContactSortTest.kt`**

Add tests pinning `ContactSort.sortedAlphabetical`:
```kotlin
@Test
fun `sortedAlphabetical ignores starred flag and orders purely by display name`() {
    val input = listOf(
        summary(1, "Zara", starred = true),
        summary(2, "Alice", starred = false),
        summary(3, "Élodie", starred = false),
        summary(4, "", starred = true),
    )
    assertEquals(
        listOf(2L, 3L, 1L, 4L),
        ContactSort.sortedAlphabetical(input).map { it.id },
    )
}
```
Also assert `ContactsUiState(contacts = input).favourites.map { it.id } == listOf(1L, 4L)` (favourites sorted alphabetically, unnamed last) and `ContactsUiState(contacts = input).allAlphabetical.map { it.id } == listOf(2L, 3L, 1L, 4L)`.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "com.crowleysimon.contacts.data.ContactSortTest" --console=plain`
Expected: FAIL with unresolved reference `sortedAlphabetical` / `favourites`.

- [ ] **Step 3: Implement `ContactSort.compareAlphabetical` / `sortedAlphabetical` and `ContactsUiState` computed properties**

In `ContactSort.kt`:
- Extract the name-only comparison from `compare` into `fun compareAlphabetical(a: ContactSummary, b: ContactSummary): Int` (blank names last, accent/case-insensitive `sortKey`, raw case-insensitive tie-break).
- Delegate `compare(a, b)` to check `a.starred != b.starred` first, then `compareAlphabetical(a, b)`.
- Add `fun sortedAlphabetical(contacts: List<ContactSummary>): List<ContactSummary> = contacts.sortedWith(::compareAlphabetical)`.

In `ContactsViewModel.kt`:
- Add derived properties on `ContactsUiState`:
  - `val favourites: List<ContactSummary> get() = ContactSort.sortedAlphabetical(contacts.filter { it.starred })`
  - `val allAlphabetical: List<ContactSummary> get() = ContactSort.sortedAlphabetical(contacts)`

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests "com.crowleysimon.contacts.data.ContactSortTest" --console=plain`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/crowleysimon/contacts/data/ContactSort.kt \
        app/src/main/java/com/crowleysimon/contacts/ui/ContactsViewModel.kt \
        app/src/test/java/com/crowleysimon/contacts/data/ContactSortTest.kt
git commit -m "feat: add alphabetical contact sorting and favourites state slicing"
```

---

### Task 2: Optional Number Shortcut Support on `ContactRow` & String Resources

**Files:**
- Modify: `app/src/main/java/com/crowleysimon/contacts/ui/components/ContactRow.kt`
- Modify: `app/src/main/res/values/strings.xml`
- Test: `app/src/test/java/com/crowleysimon/contacts/ui/screens/home/HomeScreenTest.kt` (new assertions added in Task 3; compile-checked here)

**Interfaces:**
- Consumes: `FocusableRow`, `shortcutNumberFor`, `Modifier.numberedSemantics`
- Produces:
  - `ContactRow(contact: ContactSummary, index: Int, focused: Boolean, onClick: () -> Unit, showShortcut: Boolean = true, showFavouriteMark: Boolean = true)`
  - String resources in `strings.xml`:
    - `tab_favourites` = `"Favourites"`
    - `tab_all` = `"All"`
    - `favourites_empty_title` = `"No favourites yet"`
    - `favourites_empty_subtitle` = `"Press → for all contacts, or star one from Actions"`
    - `favourites_empty_subtitle_read_only` = `"Press → for all contacts"`
    - `<plurals name="favourites_subtitle">` (`one` = `"%d favourite"`, `other` = `"%d favourites"`)
    - `<plurals name="all_contacts_subtitle">` (`one` = `"%d contact"`, `other` = `"%d contacts"`)

- [ ] **Step 1: Add string and plural resources in `app/src/main/res/values/strings.xml`**

Add `tab_favourites`, `tab_all`, `favourites_empty_title`, `favourites_empty_subtitle`, `favourites_empty_subtitle_read_only`, and the two `<plurals>` blocks under the `<!-- List -->` section. Keep `list_subtitle` if any existing screen/test references it, or remove only after verifying zero callers remain.

- [ ] **Step 2: Update `ContactRow` signature in `ContactRow.kt`**

Add optional parameters with backwards-compatible defaults so `SearchScreen` continues compiling unchanged:
```kotlin
@Composable
fun ContactRow(
    contact: ContactSummary,
    index: Int,
    focused: Boolean,
    onClick: () -> Unit,
    showShortcut: Boolean = true,
    showFavouriteMark: Boolean = true,
)
```
- Pass `shortcutNumber = if (showShortcut) shortcutNumberFor(index) else null` to `FocusableRow`.
- Apply `.then(if (showShortcut) Modifier.numberedSemantics(index, label) else Modifier)` on the name `Text`.
- Guard the star `Icon` with `if (showFavouriteMark && contact.starred)` (on the `Favourites` tab every row is already a favourite, so callers can pass `showFavouriteMark = false` to avoid redundant stars while keeping the star visible on `All` and `Search`).

- [ ] **Step 3: Run existing unit tests to confirm zero regressions**

Run: `./gradlew :app:testDebugUnitTest --tests "com.crowleysimon.contacts.ui.screens.search.SearchScreenTest" --console=plain`
Expected: PASS.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/crowleysimon/contacts/ui/components/ContactRow.kt \
        app/src/main/res/values/strings.xml
git commit -m "feat: support optional numpad shortcuts on ContactRow and add tab strings"
```

---

### Task 3: Add `HomeTab` (`Favourites` / `All`), Tab Switching, Empty States & `All`-Tab T9 Digit Handoff in `HomeScreen`

**Files:**
- Modify: `app/src/main/java/com/crowleysimon/contacts/ui/screens/home/HomeScreen.kt`
- Test: `app/src/test/java/com/crowleysimon/contacts/ui/screens/home/HomeScreenTest.kt`

**Interfaces:**
- Consumes:
  - `ContactsUiState.favourites`, `ContactsUiState.allAlphabetical` (Task 1)
  - `ContactRow(..., showShortcut, showFavouriteMark)` and tab strings/plurals (Task 2)
  - `com.crowleysimon.family.ui.components.HomeTabs`
  - `AppController.setDigitHandler` / `clearDigitHandler`
- Produces:
  - `enum class HomeTab { Favourites, All }`
  - `HomeCallbacks(..., val onDigitSearch: (Char) -> Unit = {})`
  - `HomeScreen(state: ContactsUiState, callbacks: HomeCallbacks, controller: AppController? = null, initialTab: HomeTab = HomeTab.Favourites, modifier: Modifier = Modifier)`
  - `HomeRoute` wires `onDigitSearch = { digit -> viewModel.setQuery(digit.toString()); navigator.push(Screen.Search) }`

- [ ] **Step 1: Write failing screen tests in `HomeScreenTest.kt`**

Update existing `HomeScreenTest` cases for the new two-tab default and add focused tests covering:
1. `defaultsToFavouritesTabShowingOnlyStarredWithShortcuts`: seeds 1 starred (`Zara`) and 1 unstarred (`Alice`); asserts `Favourites` tab is selected, `Zara` is displayed with numbered semantics (`"1 Zara"`), `Alice` is not displayed, and header subtitle reads `"1 favourite"`.
2. `switchingToAllTabShowsAlphabeticalListWithoutShortcutChips`: clicks `"All"` tab (and in a sibling test sends `Key.DirectionRight`); asserts `"Alice"` and `"Zara"` are displayed alphabetically, no `"1 Alice"` numbered semantics exist, and header subtitle reads `"2 contacts"`.
3. `emptyFavouritesShowsGuidanceAndAllowsSwitchingToAllWithDpadRight`: seeds unstarred `"Alice"` only; asserts `"No favourites yet"` and `"Press → for all contacts, or star one from Actions"` are displayed; presses `Key.DirectionRight` on the screen and asserts `"Alice"` becomes displayed on `All`.
4. `emptyFavouritesReadOnlyUsesReadOnlyGuidance`: revokes write permission, seeds unstarred `"Alice"`; asserts `"Press → for all contacts"` is displayed (does not suggest Actions starring).
5. `digitOnAllTabTriggersDigitSearchCallbackWhileFavouritesKeepsSpeedDial`: verifies `controller.handleDigit('2')` returns `false` on `Favourites` (no digit handler installed, so `DpadList` owns `1–9`), switches to `All`, verifies `controller.hasDigitHandler() == true` and `controller.handleDigit('2')` invokes `onDigitSearch('2')`.
6. `switchingTabsPreservesEachTabsSelectedIndexAndUnstarringLastFavouriteDoesNotCrash`: verifies separate `selectedFavourites` / `selectedAll` indices and safe coercion to `0` when `favourites` empties.

- [ ] **Step 2: Run `HomeScreenTest` to verify failure**

Run: `./gradlew :app:testDebugUnitTest --tests "com.crowleysimon.contacts.ui.screens.home.HomeScreenTest" --console=plain`
Expected: FAIL (missing `HomeTab`, `HomeTabs`, `onDigitSearch`, and tab behavior).

- [ ] **Step 3: Implement tabbed `HomeScreen` and `HomeRoute` in `HomeScreen.kt`**

Implement with these exact behaviors:
- State:
  - `var activeTab by rememberSaveable { mutableStateOf(initialTab) }`
  - `var selectedFavourites by rememberSaveable { mutableIntStateOf(0) }`
  - `var selectedAll by rememberSaveable { mutableIntStateOf(0) }`
  - `visibleContacts = if (activeTab == HomeTab.Favourites) state.favourites else state.allAlphabetical`
  - `selected` reads/writes the active tab's index; `LaunchedEffect(activeTab, visibleContacts.size)` coerces the active tab's index into `0..maxOf(0, visibleContacts.lastIndex)`.
- Tab cycling helper `switchTab(direction: Int)`:
  - Wraps between `HomeTab.Favourites` and `HomeTab.All`.
  - Wire it to **both** `DpadList(onHorizontal = { switchTab(it); true })` **and** a focusable empty-state container (`FocusRequester` requested when `visibleContacts.isEmpty()` with `onPreviewKeyEvent` handling `Key.DirectionLeft` / `Key.DirectionRight` on `KeyDown`), so `←`/`→` switches tabs even when `Favourites` (or `All`) is empty!
- Digit handler on `All` tab:
  - `DisposableEffect(controller, activeTab)`: when `activeTab == HomeTab.All`, call `controller?.setDigitHandler(owner) { digit -> latestCallbacks.onDigitSearch(digit); true }`; when `activeTab == HomeTab.Favourites`, call `controller?.clearDigitHandler(owner)`. Always `clearDigitHandler(owner)` in `onDispose`.
- UI chrome:
  - `ScreenHeader`: title = `R.string.title_contacts`, subtitle = `pluralStringResource(R.plurals.favourites_subtitle, ...)` on `Favourites` or `pluralStringResource(R.plurals.all_contacts_subtitle, ...)` on `All`.
  - `HomeTabs(labels = listOf(stringResource(R.string.tab_favourites), stringResource(R.string.tab_all)), selectedIndex = activeTab.ordinal, onSelect = { activeTab = HomeTab.entries[it] })`.
  - `DpadList`:
    - `keyOf = { "${activeTab.name}:${it.id}" }`
    - `numberedItems = if (activeTab == HomeTab.Favourites) minOf(visibleContacts.size, 9) else 0`
    - `ContactRow(contact, index, focused, onClick, showShortcut = activeTab == HomeTab.Favourites, showFavouriteMark = activeTab == HomeTab.All)`
  - Empty states:
    - If `state.contacts.isEmpty()` → existing `list_empty_title` / `list_empty_subtitle(_read_only)`.
    - Else if `activeTab == HomeTab.Favourites && state.favourites.isEmpty()` → `favourites_empty_title` / `favourites_empty_subtitle` (or `favourites_empty_subtitle_read_only` when `!canWrite`).
  - `HintBar`: unchanged contract (`Call` New contact when writable, `*` Actions when `visibleContacts.isNotEmpty()`, `#` Search — never `OK`, `1–9`, or `←→ Tabs` since `HomeTabs` is visible).
- `HomeRoute`: wire `onDigitSearch = { digit -> viewModel.setQuery(digit.toString()); navigator.push(Screen.Search) }`.

- [ ] **Step 4: Run `HomeScreenTest` to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests "com.crowleysimon.contacts.ui.screens.home.HomeScreenTest" --console=plain`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/crowleysimon/contacts/ui/screens/home/HomeScreen.kt \
        app/src/test/java/com/crowleysimon/contacts/ui/screens/home/HomeScreenTest.kt
git commit -m "feat: add Favourites speed-dial and All tabs to Contacts HomeScreen"
```

---

### Task 4: End-to-End Flow Integration Tests & Updating Existing Flow Suites

**Files:**
- Create: `app/src/test/java/com/crowleysimon/contacts/ContactsTabsAndSpeedDialFlowTest.kt`
- Modify (align existing fixtures/navigation to the new Favourites-first Home):
  - `app/src/test/java/com/crowleysimon/contacts/ContactsBrowseAndDetailFlowTest.kt`
  - `app/src/test/java/com/crowleysimon/contacts/ContactsActionsAndDeleteFlowTest.kt`
  - `app/src/test/java/com/crowleysimon/contacts/ContactsCreateEditDeleteFlowTest.kt`
  - `app/src/test/java/com/crowleysimon/contacts/ContactsDetailIntentsAndNavigationFlowTest.kt`
  - `app/src/test/java/com/crowleysimon/contacts/ContactsEditAndDiscardFlowTest.kt`
  - `app/src/test/java/com/crowleysimon/contacts/ContactsHeldKeyAndEmptyStateFlowTest.kt`
  - `app/src/test/java/com/crowleysimon/contacts/ContactsReadOnlyPermissionFlowTest.kt`
  - `app/src/test/java/com/crowleysimon/contacts/ContactsSearchAndLifecycleFlowTest.kt`
  - `app/src/test/java/com/crowleysimon/contacts/ContactsSearchKeypadFlowTest.kt`

**Interfaces:**
- Consumes: Real `MainActivity` + Hilt + `FakeContactsRepository` + real `Activity.dispatchKeyEvent` (`KeyEvent.KEYCODE_DPAD_RIGHT`, `KEYCODE_DPAD_LEFT`, `KEYCODE_1`..`KEYCODE_9`, `KEYCODE_CALL`, `KEYCODE_STAR`, `KEYCODE_POUND`, `KEYCODE_BACK`).
- Produces: Full green JVM integration suite proving every tab, speed-dial, T9-from-All, empty-favourites, unstar, create, and recreation flow end-to-end.

- [ ] **Step 1: Create `ContactsTabsAndSpeedDialFlowTest.kt` (gold-standard Hilt flow tests)**

Test all end-to-end keypad paths through `MainActivity.dispatchKeyEvent`:
1. `favouritesTabIsDefaultAndNumberKeyOpensStarredContact`: seeds starred `"Maya Lin"` (id 2) and unstarred `"Alice Smith"` (id 1); launches directly onto `Favourites`, asserts `"Maya Lin"` is visible and `"Alice Smith"` is not; presses `KEYCODE_1` → asserts `Screen.Detail(2L)`.
2. `emptyFavouritesSwitchesToAllOnDpadRightAndTypingDigitOpensPreseededSearch`: seeds only unstarred `"Alice Smith"` and `"Zoe Parker"`; asserts `"No favourites yet"`; presses `KEYCODE_DPAD_RIGHT` → asserts `"Alice Smith"` and `"Zoe Parker"` appear; presses `KEYCODE_9` (T9 for `Z`) → asserts `Screen.Search` opens with `"9"` in `search-field` and `"Zoe Parker"` matched (NOT opening a row!).
3. `backFromDetailPreservesAllTabAndFocusedRow`: switches to `All`, moves down to row 1 (`Zoe Parker`), presses `DPAD_CENTER` → `Screen.Detail(2L)`, presses `KEYCODE_BACK` → remains on `All` tab with `"Zoe Parker"` still selected (verified by pressing `KEYCODE_STAR` → `Screen.Actions(2L)`).
4. `starringFromAllMakesContactAppearOnFavouritesAndUnstarringLastReturnsCleanly`: opens `All`, stars `"Zoe Parker"` via `*` → `OK`, switches to `Favourites` → `"Zoe Parker"` appears at slot 1; unstars it via `*` → `OK` → `"No favourites yet"` renders without crash and `KEYCODE_DPAD_RIGHT` returns to `All`.
5. `creatingNewUnstarredContactFromFavouritesShowsInAllWithoutBreakingFavourites`: starts on empty `Favourites`, presses `KEYCODE_CALL`, saves `"Samira"`, returns to `Home` without crash, presses `KEYCODE_DPAD_RIGHT` → `"Samira"` appears on `All`.
6. `heldDigitOnAllTabOpensSingleSearchWithSingleDigit`: switches to `All`, dispatches `holdKey(KeyEvent.KEYCODE_2, repeats = 3)` → single `Screen.Search` with `"2"` (not `"2222"`).
7. `activityRecreationPreservesAllTab`: switches to `All`, calls `composeRule.activityRule.scenario.recreate()` → still on `All` tab.

- [ ] **Step 2: Update existing flow tests for the two-tab default**

For each existing flow test that previously assumed `Home` listed unstarred contacts on launch:
- Where the test exercises general list browsing/editing/deleting/actions on unstarred contacts, either press `KEYCODE_DPAD_RIGHT` in `setUp()` (or at the start of the test) to enter `All`, or mark fixtures `starred = true` where the test specifically exercises `1–9` speed-dial shortcuts from `Home` (such as `ContactsBrowseAndDetailFlowTest.selectingAggregatedContactWithDuplicatePhonesAndEmailsDoesNotCrash` and `ContactsDetailIntentsAndNavigationFlowTest`).
- Keep `ContactsActionsAndDeleteFlowTest.favouriteToggleRoundTripReordersHomeList` updated to verify the real new round-trip: starring a contact on `All` adds it to `Favourites` slot `1`, and unstarring removes it from `Favourites`.

- [ ] **Step 3: Run the full unit + integration test suite (Gate 1)**

Run: `./gradlew :app:testDebugUnitTest --console=plain`
Expected: PASS — 100% of unit, screen, and Hilt flow tests green.

- [ ] **Step 4: Run Android Lint as a separate invocation (Gate 2)**

Run: `./gradlew :app:lintDebug --console=plain`
Expected: PASS — 0 errors, no unused/missing string or plural warnings.

- [ ] **Step 5: Commit**

```bash
git add app/src/test/java/com/crowleysimon/contacts/
git commit -m "test: cover Favourites speed-dial, All T9 handoff, and update Contacts flow tests"
```

---

### Task 5: Update Family Guidelines & Screenshots (Optional Follow-up)

**Files:**
- Modify: `../family/guidelines.md` (document the suite-wide `1–9` chip rule: bounded menus/controls/speed-dial vs. unbounded streams + Contacts' `Favourites`/`All` T9-on-All convention)
- Update screenshots in `Contacts/docs/screenshots/` on next emulator/device pass.

- [ ] **Step 1: Append the `1–9` chip rule to `../family/guidelines.md` §1**

Record the family-wide distinction (bounded menus, settings, quick controls, and speed-dial tabs carry `1–9` chips; chronological feeds and full A–Z lists omit them to preserve `270 dp` text width, with Contacts' `All` tab handing digits `0–9` straight to T9 Search).

- [ ] **Step 2: Commit docs update in `../family`**

```bash
git -C ../family add guidelines.md
git -C ../family commit -m "docs: record 1-9 numpad shortcut split and Contacts Favourites/All tab contract"
```
