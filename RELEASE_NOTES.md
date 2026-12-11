OpenMindy 1.2.1

- **Fixed a start-up crash** of release builds when the MindySpace Quick Widget page was composed (the same failure seen with 1.1.0).

---

OpenMindy 1.2.0

- **Search learns what you open:** among apps that match equally well, the one you chose last time for the same short query comes first, then the ones you open most (recent use counts more). Typing an app's full name still puts it first. Magic Box settings → Clear app usage resets it. Stored only on this phone.
- **Never in recents:** OpenMindy no longer appears in the recent apps list, Settings included.
- **Safer release builds:** the code optimizer runs in compatibility mode, avoiding the start-up failure seen with 1.1.0.

---

OpenMindy 1.1.1

- **Crash report:** if OpenMindy stops, a screen shows the error with Copy and Share buttons, so it can be reported and fixed.

---

OpenMindy 1.1.0

- **Rename apps:** long-press an app in All apps → Rename. The new name is used everywhere in OpenMindy (Home, All apps, Quick Apps, Magic Box search, app pickers) and in alphabetical order; search also finds the app by its original name. An empty name or "Restore name" brings the original back. Names are included in OpenMindy backups and removed when the app is uninstalled.
- **All apps opens at the beginning** of the alphabet instead of the letter M.

---

OpenMindy 1.0.9

- **Favourites look like any other conversation** in the list (red outline while unread, theme colour once read); they stay pinned at the top.
- **Deleted conversations stay deleted after an update or restart:** they come back only with a new message.

---

OpenMindy 1.0.8

- **No conversation counter:** the Conversations button on Home lights up red when something is unread (favourites keep their own colour) instead of showing a number.
- **Read state in the list:** every conversation has an outline, red while it has unread messages and the theme colour once read. Favourites keep their own colour.
- Favourite lights follow the same unread rule: answered conversations or ones whose notification went away no longer light up.

---

OpenMindy 1.0.7

- **Conversation counter shows unread only:** the number on Home counts conversations with new messages you have not opened in OpenMindy. Conversations you opened, answered, or whose notification went away are not counted.

---

OpenMindy 1.0.6

- **Lighter conversations:** the conversation list is computed once and shared by Home, Conversations and MindySpace, and a new message only rebuilds its own conversation instead of the whole history.
- **No duplicate messages** when an app re-posts the same plain notification.

---

OpenMindy 1.0.5

- **Battery:** Mindy's breathing animation no longer runs on the hidden Mindy's Day page while Home is open; the conversation light blinks for 12 seconds and then stays lit without animating; MindySpace full screen keeps the display awake only while charging; conversation history is written less often and off the main thread.
- **Conversation badge** counts conversations with a posted notification, not every saved conversation.

---

OpenMindy 1.0.4

- **One thread per chat:** replies that WhatsApp and similar apps add to their notification as "You" are now recognised as your own messages, so they no longer create a second conversation named after you. A chat also keeps the same conversation when its contact match changes between notifications.

---

OpenMindy 1.0.3

- **Cleaner @ results:** with automatic sending, the contacts section names the app it sends with (for example "Contacts · WhatsApp"), people who already have a chat in that app are not repeated as contacts, and Enter opens the existing chat first.
- **No more BETA row for names:** "Write to …" only appears for phone numbers or when nothing else matches.
- **Direct send when possible:** with automatic sending on, an @ message to a chat that has a notification with quick reply is sent from OpenMindy without opening the app.

---

OpenMindy 1.0.2

- **Conversation history:** conversations stay after you reply or their notification goes away, until you swipe them away (or delete them inside the conversation). History is kept only on this phone, in a folder that is never backed up. Quick reply works while the app's notification is posted; otherwise the conversation opens the exact chat in its app.
- **Choose the apps in Conversations:** Settings → Messaging → Conversations. Turn on "Only apps I choose" and pick apps; picked apps count with all their notifications, even those not marked as messages.
- **Older messages show their date** in the conversation list.

---

OpenMindy 1.0.1

- **Smoother Home pages:** the pager between Mindy's Day, Home and Widgets snaps faster and no longer feels stuck.
- **Mindy's Day loads faster:** its summary is cached for up to 3 hours instead of being rebuilt every time the page opens.
- **First letter never lost:** a key typed on Home always reaches the Magic Box, and typing two letters quickly no longer replaces the first with the second.
- **Home button gestures:** tap, long press and swipe up on the round button of the search bar can each run an action (Magic Box modes, voice input, Quick Apps, All apps, conversations, notifications, quick settings, camera, flashlight, lock screen or an app). Double tap locks the screen. Set them in Magic Box settings → Home button.

---

OpenMindy 1.0.0 is the first release of this personal fork of MinkLauncher OpenSource 3.2.2.

- **App search first:** typing in the Magic Box without a hotkey searches installed apps and Enter opens the first match. If nothing matches, Enter sends the text to the browser.
- **`?` searches the web:** `?` hands the text to the default or chosen browser and opens web addresses directly.
- **No file search:** local file-name search is disabled in the Magic Box.
- **No MinkPad:** the Bluetooth keyboard, trackpad and remote, and their Bluetooth and foreground-service permissions, are removed.
- **Own identity:** OpenMindy installs as `io.github.nellon86.openmindy`, checks `nellon86/openmindy` for updates, and drops the upstream Google Play beta, F-Droid, support and community links.

MinkLauncher OpenSource backups can still be imported; their MinkPad settings are ignored.
