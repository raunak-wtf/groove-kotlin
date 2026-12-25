# Games integration checks

Install the matching Groove build on two Android devices and deploy the web backend for Friends. No database migration is needed. The native catalog uses https://games.raunak.wtf/games and caches a successful response for 15 minutes.

Serve the included .well-known/assetlinks.json directly at https://games.raunak.wtf/.well-known/assetlinks.json with HTTP 200 and application/json. This file belongs to the games site. Android checks each domain independently. The alternate pocket-play-rooms.lovable.app host needs the same association to open automatically on supported devices. Check the signing fingerprint again before changing certificates. Until verification succeeds, use the in-chat Join button or Android Share to Groove.

## Chrome and embedded games (0.40.5)

Groove uses a Chrome Custom Tab by default when stable Chrome is enabled. Turn off **Use Chrome for games** to use the built-in player. If Chrome cannot handle the launch, Groove falls back to that player. Browser and embedded storage are separate. Returning to the same engine restores its own guest profile.

1. In Chrome mode launch a solo world, tap the music note or open **Groove music** from the tab menu, then choose a track. Confirm playback, pause, next, previous and returning to the same world.
2. In a multiplayer lobby create a room, open **Music and invitations**, and send the code to the originating chat. Only room codes from trusted URLs for the selected game should be suggested. If Chrome omits the URL, enter the code shown by the game.
3. Close the tab. Check that Groove returns to the previous screen and clears shared presence. Verify behavior with Chrome disabled and with embedded mode selected.
4. The following checks apply to embedded mode. Chrome manages orientation, navigation, tab closing and browser storage in Chrome mode.

## Device acceptance

1. Open + → Games. Confirm SVG artwork and player counts. Rotate from Chess to Blockcraft and verify that leaving restores the original orientation.
2. In a mutual DM or a group, pick Start a game. Choose Chess, open the lobby and create a room. Tap Invite and confirm the recipient. If the room code was not captured, enter the six-character code shown by the lobby.
3. Join from the other device. Check player names and real-time moves. Verify the same flow for an encrypted DM. Share a link outside Groove and confirm that it contains the room and game only.
4. Start a song from the music note. Test pause, resume and skip without resetting the game. Check Back → Keep playing and Close → Leave.
5. Enable activity sharing under Friends. Verify the second account sees the game without the room code. Disable sharing and check that activity disappears. A crashed session expires after 75 seconds. Friends refresh while visible every 30 seconds.
6. Verify airplane mode, catalog failure, rejected room codes and an unavailable WebView. Game activity uses process-local storage like live chat. Multiple independent web processes require shared presence or routing to the same process.

## Blockcraft startup regression

- Launch solo in landscape on a 1024 × 600 tablet with the mini-player visible. Confirm the canvas fills the space between the two bars and touch controls work. Repeat after closing and reopening the game.
- On WebViews without dynamic viewport units, check the world still has a nonzero height after rotation. The compatibility rule applies to the game's existing Tailwind height classes.
- Throttle startup beyond 25 seconds. The WebView must stay mounted. Use the overflow menu to reload in a frame, then switch back to direct view. Confirm guest identity, music controls and invitation room detection in both modes. Reload should bypass the WebView cache.
- Both modes use Android System WebView. On an obsolete engine or a device without WebGL 2, check Open in browser in the overflow menu. The browser should open the game once without reopening Groove. Browser storage is separate from the WebView guest profile.
- Open the Chess lobby to check that games without a canvas finish loading. Disable the network during startup and check music controls stay accessible on the error screen.

## Built-in client

The files in `app/src/main/assets/arcade` were exported from `raunak-wtf/remix-of-pocket-arcade` commit `f996596`. In that checkout, enable `license: true` in the Vite build options. Copy this folder's `export-android.mjs` into the game's `scripts` directory. Run `bun install --frozen-lockfile`, `npm run build` and `node scripts/export-android.mjs` with Node 22. Replace the Android arcade assets with the output in `.output/android/arcade`, including notices. Only public browser files belong in the APK. Multiplayer requires an internet connection.
