# Games integration checks

Install the matching Groove build on two Android devices and deploy the web backend for Friends. No database migration is needed. The native catalog uses https://games.raunak.wtf/games and caches a successful response for 15 minutes.

Serve the included .well-known/assetlinks.json directly at https://games.raunak.wtf/.well-known/assetlinks.json with HTTP 200 and application/json. This file belongs to the games site. Android checks each domain independently. The alternate pocket-play-rooms.lovable.app host needs the same association to open automatically on supported devices. Check the signing fingerprint again before changing certificates. Until verification succeeds, use the in-chat Join button or Android Share to Groove.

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

## Built-in client (0.40.4)

The bundled files under `app/src/main/assets/arcade` come from `raunak-wtf/remix-of-pocket-arcade` commit `68b363c`. Follow that repository's Android WebView build instructions to regenerate them. No backend credentials or server code are needed. The local WebView serves only the five supported play routes and matching static assets. Multiplayer still needs a connection. For a new game or to compare a live fix, use **Game options → Reload from website**. Both modes should retain the same guest ID and display name.
