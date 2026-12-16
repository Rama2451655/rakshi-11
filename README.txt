VERSION 2.27 (SCREEN OVERLAYS: type, draw and pin on screen)
- FLOATING BUBBLE: "Riya, show the bubble" puts a small R on the screen (drag it anywhere). Tap = typing bar, hold = draw. "hide the bubble" removes it. It comes back by itself when Accessibility restarts.
- TYPING BAR over any app: "Riya, open the command bar" | "let me type". Type a command and press ASK RIYA (it works exactly like a spoken command, no name needed), or type text and press TYPE IN APP (it goes into the text box you were in). Good for quiet places and for names the microphone gets wrong.
- DRAW ON SCREEN: "Riya, draw on screen" | "circle" | "mark the screen". Draw with your finger, optionally type a question, press ASK (or say "what is this" / "explain this"). Riya takes a picture of the screen, paints your marks on it and asks Gemini about the marked part. COLOR, UNDO, KEEP (leaves the drawing on screen and lets touches through) and X are in the top bar. "clear drawings" removes everything.
- PIN TEXT ON SCREEN: "Riya, write call Ramu on screen" | "pin buy milk on screen" | "show my to-do list on screen" (also shopping list, notes). Yellow notes float over every app, drag to move, tap the cross to remove. "clear screen notes" removes all.
- ANSWER CARD: answers about the marked screen are shown in a card at the bottom (tap to close) and spoken.
- NEEDS: Accessibility ON (the overlays are drawn by the accessibility service, so there is no extra permission) and a Gemini key for the AI parts. Turn Accessibility OFF and ON once after installing this version, because it now also asks for the screenshot ability.
- PRIVACY: the screenshot (with your marks) leaves the phone only when you press Ask / say what is this. It is never stored. Banking / payment apps and screens that show a password, PIN, OTP or card number are refused.
- LIMITS: the screenshot needs Android 11 or newer (older phones answer from the screen text instead). Some apps block screenshots (they show black); then the answer will be poor. NOT COMPILED OR TESTED ON A PHONE: if GitHub Actions shows a compile error send me the red lines. Some phones may not show the keyboard over the typing bar; if so tell me the phone model.

VERSION 2.26 (SKY PACK: more of OpenAI Skydive)
- WRITE WITH AI in any app: tap the text box, say "Riya, rewrite this" | "fix the grammar in this" | "shorten it" | "make it more polite" | "expand this". Then "undo" brings the old text back (10 minutes). "write a thank you note here" types new text at the cursor. "reply here" / "reply here saying I am coming" reads the chat on screen, types a reply, reads it to you and presses Send only after your "yes".
- ASK ABOUT THE SCREEN: "on this page who sent it" | "in this mail when is the meeting" | "save this page to notes" | "what can I do here".
- TAP BY NAME: "tap Search" | "press the Save button" | "swipe left" | "scroll down". Send / pay / delete / call etc. ask for your yes first. Banking and payment apps are refused.
- CALENDAR: "add meeting with Ramu tomorrow 4 pm to my calendar": the calendar opens filled in, say yes and Riya presses Save.
- REMINDERS: "remind me to call mom at 6 pm" | "remind me in 20 minutes to ..." (timer or alarm; more than a day away opens the calendar).
- MAIL: "write a mail to Ramu about the report": Riya writes it, opens your mail app (address taken from Contacts if saved) and presses Send after your yes.
- NAVIGATE: "navigate to <place>" opens Google Maps navigation.
- NOTES AND LISTS: "add a note ..." | "read my notes" | "delete last note" | "add milk to my shopping list" | "read my to-do list" | "remove milk from my shopping list" | "clear my to-do list". Stored on the phone only.
- DAILY BRIEF: "brief me": date, to-do list and notifications that need attention, in a few sentences.
- ROUTINES: "create routine morning to open weather and read my notifications" then "run morning" | "list my routines" | "delete routine morning". A routine runs on autopilot.
- AUTOPILOT: up to 25 steps / 3 minutes, can long-press and swipe between pages. "what did you just do" lists the last steps, "continue" carries on a task that stopped.
- CLIPBOARD: "copy that" (my last answer) | "copy this page" | "paste" | "summarize clipboard" (Android only lets an app read the clipboard while it is in front, so this one may say it cannot see it).
- NEEDS: Accessibility ON and a Gemini key for everything that reads the screen or writes text; notes, lists, routines (saving), navigate and copy work without.
- HONEST LIMITS: not compiled or tested on a phone (see v2.23 note). If GitHub Actions shows a compile error send me the red lines. I did not add reading your calendar (needs a new permission) or controlling banking / payment apps (refused on purpose).

VERSION 2.25 (guide + speed)
- NEW IN-APP GUIDE: Features tab now starts with "Start here", "How to talk to me" and has Speed tips, Troubleshooting, Privacy & safety and an All commands cheat sheet. Search works on all of it. Say "Riya, help" for a spoken summary.
- SPEED: (1) Gemini helper calls (screen, translate, summaries, Autopilot) now share ONE time limit instead of waiting per model, so a failing model can no longer add 20+ seconds. (2) They run on their own threads, not behind the main AI queue. (3) The connection to Google is re-opened in the background when it has been idle, so the first request does not pay for DNS + TLS. (4) Autopilot waits for the screen to really change and settle (usually 0.3-1 s) instead of fixed 0.5-1.8 s pauses, and sends a smaller screen list.
- HONEST LIMIT: "no delay" is not possible: hearing the end of your sentence (~0.2 s), Bluetooth (~0.2 s) and the network answer (~0.5-1.5 s) always remain. Not measured on a phone.

VERSION 2.24 (AUTOPILOT, Riya's version of OpenAI Skydive)
- Say: "Riya, autopilot open Gmail and write a mail to Ramu saying I will be late" | "autopilot turn on dark mode" | "autopilot find Wi-Fi settings". (The word "skydive" works too.)
- Riya looks at the screen, asks Gemini for ONE next action (press, type, scroll, back, home, open an app), does it, looks again, and repeats until the task is done. Up to 15 steps / 2 minutes.
- YOU STAY IN CONTROL: the main screen shows every step (yellow text). Say "Riya, stop" (or the stop word) and it ends at once. Riya never runs without you asking.
- SAFETY CHECKS before every action: banking / payment / UPI apps and screens that show a password, PIN, OTP, card or account number are refused; password boxes are never typed into; buttons like send, post, pay, buy, delete, call, confirm make Riya ask "Say yes to continue" first (no answer = no). The phone must be unlocked.
- PRIVACY: while a task runs, the visible screen text goes to Gemini. Nothing is stored. Screen pictures and microphone audio are never kept.
- NEEDS: Accessibility ON, Gemini key, internet. Speed depends on the network: about 1-3 seconds per step, so a task takes tens of seconds, not instant like a Mac with OpenAI's own model.
- NOT TESTED ON A PHONE (see v2.23 note). Apps that hide their screen from Accessibility (some games, banking, video players) cannot be operated.

VERSION 2.23 (memory, screen, notifications, translation)
- MEMORY: "Riya, remember that my mother's birthday is in May" | "what do you remember about me" | "forget the birthday" | "forget everything" | "new conversation". Remembered facts are added to every Gemini answer. The last few turns of chat are kept (12 hours) so a follow-up still works after Riya restarts. Stored only on the phone.
- SCREEN: "what's on my screen" | "summarize this page" | "explain this" | "read this article" | "translate this page to Hindi". Riya reads the visible text of the app (Accessibility ON, Gemini key needed, phone unlocked) and answers aloud. Screens that look private (password, PIN, OTP, payment) are never sent.
- NOTIFICATIONS: first time, say "read my notifications": Riya opens Settings > Notification access, switch Riya ON (Android 13+: Settings > Apps > Riya > 3-dot menu > Allow restricted settings first).
  "read my messages" | "any new notifications" | "summarize my notifications" (Gemini short summary) | "what did I miss". OTP / security messages are never read aloud or sent to Gemini. Nothing is read while the phone is locked. Notifications are kept in memory only.
- SMART REPLY: "reply to Ramu saying I am coming" or just "reply to the last message" (Gemini writes a short reply in the same language). Riya reads it back; say "yes" to send, or tell her what to change ("make it shorter", "say sorry also"). Nothing is ever sent without your yes. Works for chat apps that show a Reply button in the notification (WhatsApp, Telegram, SMS ...).
- TRANSLATE: "translate good morning to Telugu" | "say thank you in Hindi" | "how do you say where is the station in Tamil".
- LIVE INTERPRETER: "interpreter Telugu and English" (two people take turns: after each translation Riya listens in the language just spoken) or "interpreter Telugu" (everything you say is spoken in Telugu). "Stop interpreter" ends it (also off after 15 idle minutes). For Telugu / Hindi hearing use Google speech (offline hearing OFF) and install the voices in Text-to-speech settings.
- NOT TESTED ON A PHONE: this version was written without building it. If GitHub Actions shows a compile error, send me the red lines.

VERSION 2.22 (silent next / previous / pause)
- No more voice panel popping up when you say her name + next / previous / pause (it showed whenever the video was paused or between two reels). The panel stays away while a video / music plays, for 5 s after it stops, and for 25 s after any media command.
- "Next / previous song" no longer opens a music app or speaks when the song is still loading: it only presses Play if the player paused itself. Media commands never speak, hum or buzz.

VERSION 2.21 (repeat commands)
- "next next next" (or "previous previous") in one sentence now does it that many times, one after the other (0.45 s apart so every reel / video / song has really changed). Each separate "next" you say is a new command every time, with no limit and no cool-down.

VERSION 2.20 (no waiting that is not needed)
- UNLOCK: the lock screen is looked at every 60 ms and the PIN is typed the moment the number pad is there (before: fixed 0.7 s + 1 s waits). Digits are typed every 80 ms (before 140 ms). The task after "Unlocked" starts after 0.1 s (before 0.25 s); after a manual unlock 0.4 s (before 0.9 s).
- REELS / SHORTS: removed the second "try once more" swipe: it could skip two reels when the reel had no sound.
- YouTube: the tap that shows the player buttons waits 0.32 s (before 0.45 s).
- Not shortened on purpose: the checks after pause / play (0.45 s) only decide whether a second method is needed; the pause / play itself is sent at once. Waiting for apps to open, the phone's lock animation and Bluetooth delay are the phone's own time.

VERSION 2.19 (faster feeling)
- A very short soft "got it" tick plays the instant a question is finished (not while a video / music plays), then the answer follows as soon as it is ready.
- The end-of-sentence wait was cut from 0.30 s to 0.24 s. The name alone is still answered after 0.17 s.
- Sounds use the low-latency audio path.
- Honest limits: a reply in 10 ms is not possible. The phone must first notice you stopped talking (about 0.2 s of silence), Bluetooth earbuds add roughly 0.15-0.25 s, and an online answer needs the network (usually 0.5-1.5 s before the first words).

VERSION 2.18 (apps not opening in power saving mode)
- Power saving modes silently block apps started from the background: Riya said "Opening ..." but nothing opened. Now, 1.5 s after asking, she checks what is on the screen. If the app is not there she (1) starts it from the accessibility service, then (2) goes home and presses the app's icon (also through the app drawer). If it still fails she says the app is not allowed in super power saving mode (that mode only lets a short list of apps run; no app can override it) and tells you to add the app to that list or switch the mode off.
- Needs Riya switched on in Accessibility. For the best result also set Settings > Battery > Riya > Unrestricted and keep "Display over other apps" allowed.

VERSION 2.17 (optimisation pass)
- Speech recognition sleeps in silence (v2.16), Bluetooth/media checks are throttled (v2.16), the earbud-mic switch only looks at devices every 2 s.
- Text patterns that were rebuilt for every sentence the phone's own sound produced are now built once.
- Not changed on purpose (needs a phone to test): code shrinking (R8/ProGuard) is off because the offline speech library breaks without special rules; the rarely used command patterns are still built per command.

VERSION 2.16 (battery)
- Speech recognition now SLEEPS while it is quiet and wakes in the same instant you speak (the quiet start of the first word is kept). Most of the day is silence, so the processor works far less.
- Fewer checks in the background: Bluetooth devices looked at every 2 s instead of 4x a second, media state every 1.2 s.
- For the lowest drain: Settings > Battery > Riya > "Unrestricted"; keep the offline hearing (Vosk) on instead of Google speech, which restarts all the time.
- The battery use could not be measured while writing this: check Settings > Battery after a full day and send me the number.

VERSION 2.15 (earbud mic only for the command, then full quality again)
- Music / video plays in FULL quality. When Riya hears her name (the phone microphone, boosted) she switches to the earbuds' microphone like a phone call, takes your command, and about 1.5 seconds after the command is done Bluetooth goes back to full quality by itself.
- If only the name was said ("hmm" answer) the earbud mic stays on for up to 8 seconds waiting for the command.
- The first moment after the name can be slightly delayed while Bluetooth switches mode. The name itself must still be heard by the phone microphone (kept in a pocket the voice boost helps, it is not a guarantee).
- Settings: "Earbuds microphone ALWAYS" still keeps the earbud mic on all the time (music in call quality).

VERSION 2.14 (pocket mode for the phone microphone)
- When the phone microphone is used (music playing, or no earbud mic) your voice is lifted automatically up to 8x, plus Android's automatic gain control, so commands are heard from a pocket, a bag or across the room.
- For a guaranteed pocket / far-away result with Bluetooth earbuds switch on "Earbuds microphone ALWAYS" (music then sounds like a call).

VERSION 2.13 (full music / video quality first)
- Default: music and videos keep FULL quality. With Bluetooth earbuds Riya uses the earbuds' microphone only while NOTHING is playing; the moment a song / video starts she switches to the phone microphone, and back when it stops (no restart, no delay). Normal speaker and wired earphones are never affected.
- Settings > Hearing has two switches: "Earbuds microphone only when nothing is playing" (ON by default) and "Earbuds microphone ALWAYS" (OFF by default; every command works from a pocket / far away, but Bluetooth music turns to call quality).
- While music plays the phone microphone hears you, so keep the phone reasonably near, or use LE Audio earbuds (Android 12+), which can do both.

VERSION 2.12 (earbuds microphone by default)
- When Bluetooth earbuds are connected Riya now listens through the EARBUDS microphone by default, so every command works with the phone in a pocket, in a bag or far away. Earbuds put in or taken out are noticed within a few seconds (the ears restart by themselves, never while she is speaking).
- Settings > "Use my earbuds microphone" is ON by default (switch it off if you prefer music quality over distance; if you had switched it off before, switch it on again).
- Commands stay silent while video / music plays; her "hmm" and spoken answers play in the earbuds.
- LIMIT: classic Bluetooth cannot use the earbud microphone and play high quality music at the same time, so music sounds like a phone call while Riya listens. Earbuds with Bluetooth LE Audio (Android 12+) avoid this.

VERSION 2.11 (silent media commands)
- While a video / reel / movie / music plays Riya stays completely quiet: no speech, no sound, no buzz, and she ignores everything except her name.
- "next", "previous", "pause", "resume" (and phrases like "go to next video") now work WITHOUT the name, silently. Everything else still needs the name.
- Tip: switch on Voice Match so a voice inside the video cannot trigger next / pause.

VERSION 2.10 (next / previous really move reels, shorts and videos)
- "Go to next", "move to next video", "next reels", "skip video", "play next", "previous short" ... are all understood as plain next / previous. Before, only a few exact phrases worked; the others went to the AI, which only SAID "moving to next" and did nothing.
- Reels / Shorts: swipe up = next, swipe down = previous. If the first swipe is ignored she swipes once more. More short-video apps are recognised (ShareChat, Moj, Josh, Roposo, Kwai, Likee, Chingari, Trell, Facebook Lite).
- YouTube video: she presses the player's own "Next video" / "Previous video" button; if the buttons are hidden she taps the video once to show them, then presses. Other players use the media Next / Previous key.
- The AI brain can now also run next / previous / pause / resume for Telugu and Hindi commands.
- NEEDS: Riya switched ON in Accessibility (Settings > Accessibility > Riya). Without it nothing can swipe or press buttons inside other apps.

VERSION 2.9 (instant "hmm", spoken unlock, name Meghna, media commands)
- NAME ONLY ("Meghna"): she now answers at once with a short "hmm" SOUND (no speech, so a playing video / song is not paused) and listens for about 8 seconds. Then "next", "previous", "pause", "play" work without the name.
- After one video / music command, bare "next" / "previous" / "pause" keep working for 25 seconds (also while a video plays).
- UNLOCK BY VOICE: she says "Unlocking phone." BEFORE typing the PIN and "Unlocked." the moment the phone opens, then does the task you asked. The unlock check is faster (every 40 ms).
- NAME "Meghna": spellings megna, meghana, megana, meghnaa, mehna, "meg na" are accepted. Set the name to meghna in Settings.
- QUIET WHILE SOUND PLAYS: the phone's own sound (video, reels, music) is ignored for 5 more seconds after it stops (between two songs / reels), so it is not taken as a command.

VERSION 2.8 (unlock by voice, Maya / name fixes)
- VOICE TRAINING is now 10 short sentences of 3 words each ("Open the camera", "Maya, next one" ...). Train again after updating.
- REELS / SHORTS: next / previous use a stronger swipe, YouTube Shorts is detected better, mute works even on phones that ignore the mute key, and mis-heard words (nest, paws, mood ...) are corrected.
- UNLOCK BY VOICE: Settings > Phone unlock (PIN) > type your phone PIN once > SAVE PIN. The PIN is stored encrypted (Android Keystore) on the phone only; it is NOT in the source code. When the phone is locked and a command needs it open (call, open app, play, WhatsApp, payment, Wi-Fi ...) Riya wakes the screen, swipes up, types the PIN and then does the task. "Riya, unlock" also works. Music commands (next / pause) never need unlocking.
- SAFETY: "Only my voice can unlock" is ON by default and needs Voice Match (Settings > TRAIN MY VOICE, then switch "Only respond to my voice" ON). Switch it off only if you accept that anyone who says the name can unlock the phone.
- PAYMENTS: if the payment app asks to be unlocked (app PIN / passcode / screen lock) Riya types the same PIN, at most twice. She never types the UPI PIN and refuses any screen that mentions UPI, a bank or an amount. She still stops at the UPI PIN screen for you to type it.
- NEEDS: Accessibility ON, number-PIN lock screen (not pattern / fingerprint only). Some phone brands hide the lock-screen keypad from apps; then Riya says she could not unlock and waits for you.
- NAME NOT HEARD (e.g. "Maya, next"): extra spellings (maia, mia, mya, "my a" ...) are accepted; while music plays they are accepted only together with next / previous / pause / play. If she still ignores you, the main screen now shows what she heard (yellow text). YouTube: she presses the player's own "Next video" button when it is on screen, otherwise the media Next key.

VERSION 2.7 (silent calls, Wi-Fi / Bluetooth, quiet while videos play)
- DURING A CALL Riya is completely silent: she never speaks and ignores ordinary talk. She keeps listening with the on-phone ears (Google speech is not used, so the call keeps the microphone) and reacts ONLY when you say her name first:
  "Riya, cut the call" (also: end the call, hang up) | "Riya, speaker on" / "speaker off" | "Riya, video call" (turns on video) | "Riya, turn on Wi-Fi" / "turn off Wi-Fi" | "Riya, turn on Bluetooth" / "turn off Bluetooth".
  Feedback is a small buzz: one buzz = done, two buzzes = could not (the reason is shown on the main screen).
  Works for normal phone calls and for WhatsApp / Meet style calls.
- WI-FI / BLUETOOTH: "Riya, turn on Wi-Fi", "turn off Bluetooth" also work any time (not only in calls). Android does not let apps switch them directly any more, so Riya opens Quick Settings and presses the tile for you (Accessibility must be ON, phone unlocked). Before this, "turn off Bluetooth" could stop Riya herself: fixed.
- QUIET WHILE VIDEO / MOVIE / MUSIC PLAYS: when anything is playing (YouTube, a movie in any app, music) Riya stays muted. Nothing is accepted without her name: no bare next / pause / stop, no music guard, no panel. Say "Riya" and then the command (or "Riya, next"). Turn it off in Features > Music by voice > "Stay quiet while a video / movie / music plays".
- LIMITS you should know: (1) some phones silence the microphone for other apps during a call, then she cannot hear you until the call ends; (2) video during a normal phone call only works if your phone, SIM and network offer video calling, otherwise there is no video button to press; (3) when the call is on speaker, the other person's voice can reach the microphone: turn on Voice Match so only you can give commands; (4) Quick Settings tiles differ per phone brand, so Wi-Fi / Bluetooth may need a small adjustment on some models.

VERSION 2.6 (instant caller name, weak-signal mode, new WhatsApp-style app)
- NEW LOOK: top bar with live status and a network chip, four swipeable screens with a bottom bar like WhatsApp: Riya (live chat bubbles + animated glow), Features (stories row + searchable list of EVERYTHING Riya can do, tap a feature to see how to use it, each shows Ready / Set up), Setup (progress bar + all steps + offline brain), Settings.
- INCOMING CALLS, 0-1 SECOND: contacts are kept in memory, so the name is found instantly. Order: saved name, then likely name (same number saved with another prefix, or the name the call log remembers), then the number digit by digit. The sentence is short ("Vinod is calling") and uses the on-phone voice, which starts immediately even with no signal. The microphone is paused only after the voice has started.
- FASTEST START: Setup > "Instant caller name" (choose Riya as call screening app). Android then gives Riya the number BEFORE the phone rings. Riya never blocks or changes a call. Without it the normal phone broadcast is used (waits at most a quarter of a second for the number).
- WEAK / NO SIGNAL: Riya watches the connection (Android's own report plus the speed of her real requests). When it is weak she automatically (1) hears you with the on-phone Vosk ears instead of Google speech, (2) speaks with the on-phone voice instead of a network voice, (3) answers non-live questions with the on-phone brain at once, and for live questions waits longer on the network. A network voice that has not started within 1.8 seconds is repeated with the on-phone voice. When the signal is good again she switches back by herself. The chip at the top shows Online / Weak / Offline.
- For the best weak-signal result: install the offline brain once (Setup) and keep the offline hearing models in the build.

VERSION 2.5: "Riya, play next song" / "play previous song" (also "next song", "skip song", "previous song", "go back one song") work in any music app and also by the music guard without the name. If music was paused it starts playing; if no music app is open it opens one.

VERSION 2.4 (music by voice + instant answers)
- MUSIC: "Riya, stop music" / "pause music" pauses whatever is playing, in ANY music app (Spotify, JioSaavn, PLAYit, YouTube Music, Gaana, Wynk ...). "Riya, start playing music" resumes it, or opens your music app and starts playing by itself (Spotify first). Name another app any time: "Riya, play music on JioSaavn". Choose your default in the app: Music by voice > CHOOSE MUSIC APP. Small buzz instead of a spoken reply, so your music is not interrupted.
- MUSIC GUARD: while music plays, a tiny word-list ear listens for only "stop music", "pause music", "next song", "previous song". Crowd and traffic talk cannot become any other command. The name is not needed for these.
- ONLY MY VOICE: for the best protection in a crowd, turn on Voice Match (TRAIN MY VOICE once). Then the music guard and every other command accept only your voice. Without Voice Match, anyone who says "stop music" near the phone can stop it. Keep the phone near you, or use earphones with a mic, in very loud places.
- Needs: Accessibility ON (backup for apps that ignore the pause/play keys), Display over other apps, and the phone unlocked to open a music app.
- INSTANT ANSWERS: Gemini now streams its answer and Riya starts speaking the first sentence right away (about one second) instead of waiting for the whole answer. Google first, offline brain only if Google fails.

VERSION 2.3 (Google first, faster, Siri-like voice)
- Every answer is asked from Google Gemini FIRST (with Google Search for live facts and on the lock screen). The offline brain answers only if Gemini fails, times out (9 seconds) or there is no internet. If the offline brain is not installed, a keyless web answer is tried, then a spoken message.
- Faster: Gemini "thinking" switched off, shorter answers, strict time limit, so a slow network never leaves you waiting.
- Voice: Riya now picks a Siri-like voice automatically (natural US English, female, network/neural when available) at a calm speed. Apple's real Siri voice cannot be installed on Android. To change: main screen > Riya's voice > CHOOSE VOICE. The first entry is "Auto: Siri-like", the ones marked with a star are the closest, the rest are below.
- For the best voice: Phone Settings > Languages > Text-to-speech > Google > install "English (United States)" voices and download the high-quality ones.
- Everyone's saved voice is reset once so the new default applies. Pick again if you want another.

VERSION 2.2 (pay by voice)
- "Riya, open PhonePe send Vinod 500" (also Paytm, Google Pay / gpay, BHIM; also "send 500 to Vinod on gpay"). Several contacts with the same name: she reads numbers, you say the number. She then repeats name and amount and waits for "yes". After yes she opens the app, finds the person, types the amount, presses pay and stops at the UPI PIN screen. YOU type the PIN; Riya never reads, hears or stores it. Limit 1,00,000 rupees. Say "stop" to cancel. Needs Accessibility ON.
- Payment apps change their screens often. If she gets stuck, the main screen shows the labels she saw (yellow text); send them to the developer to adjust the steps.

VERSION 2.1 (videos)
- While a video / reel is playing Riya switches to the offline mic, which does not pause the video, and ignores voices coming from the video (they are only commands if you say her name or Voice Match recognises you).
- Reels / Shorts control (needs Accessibility ON): next, previous, pause, play, mute, unmute. First say "Riya, next"; for the next 25 seconds just say "next" / "previous". With Voice Match on, no name is needed at all. These give a small buzz and no spoken answer, so the video is not interrupted.

VERSION 2 CHANGES
- Lock screen / online: questions are answered from the internet (Gemini + Google Search if you have a Gemini key; otherwise weather, Wikipedia and DuckDuckGo with no key). The offline brain is only the fallback.
- Google-style voice panel: four coloured bars that follow your voice, live transcript and answer. Overlay on an unlocked phone, full sheet on the lock screen. While typing it becomes a small pill at the top.
- Type by voice: no spoken messages any more (small buzz only), types exactly at the cursor / the box you last tapped, never jumps to another box.
- Voice Match: fixed lost voice prints, matches against every training sentence, new Strict/Normal/Relaxed setting. Please TRAIN MY VOICE once again after updating.
- New main screen with animated glow and bars.

BUILD THE APK
Upload this folder to GitHub, open the Actions tab, wait for "Build APK", download the Riya-APK artifact.
(Or open in Android Studio > Build > Build APK(s).)

FIRST RUN - tap the buttons in the app in order
1 Allow microphone, contacts, calls & notifications
2 Allow lock screen (Device admin)
3 Allow display over other apps
4 Allow background running (battery)  -> choose Allow
5 Allow Do Not Disturb access for Riya (this lets it mute the listening beep)
6 Enable Accessibility -> Riya -> On (only used to press Send in WhatsApp)
   (Android 13+: if it is greyed out, Settings > Apps > Riya > 3-dot menu > Allow restricted settings)
7 (Offline chat) In the app, 'Offline voice chat' card: tap DOWNLOAD (about 1.6 GB, Wi-Fi) once, or CHOOSE FILE if you already have the model file
8 Type the name (e.g. Janu) and tap START

COMMANDS (start with the name you set in the app, default Riya)
open <ANY app name>  (e.g. open Instagram, open Settings, open PhonePe)
lock screen | open camera
play <song> | play <song> on YouTube
call <name>   (if several match, Riya reads them numbered - just say the number, e.g. "three", no name needed)
send WhatsApp to <name> saying <message>
flashlight on / off
volume up / down / max / mute / 50
what's the time | what's the date
stop


NEW IN THIS VERSION
- Colourful screen with a live orb: Listening / Thinking / Speaking, plus what it heard and replied.
- Setup list shows a green tick for every step already done.
- Faster: one reused speech recogniser, instant restart, picks a contact the moment you say the number.
- Talks with you: after Riya speaks you can answer WITHOUT the name for 8 seconds.
- Small talk works offline (hello, how are you, jokes, battery, thanks, bye).
- Optional AI brain: paste an Anthropic API key in the app and Riya answers any question out loud.

OFFLINE VOICE CHAT
- Hearing: Vosk speech recognition, bundled in the APK (the GitHub build downloads the two speech models).
- Answers: Qwen2.5-1.5B running on the phone (MediaPipe). Say any question; no name needed (wake-word switch is OFF by default).
- Phone commands (open app, call, WhatsApp, flashlight...) still work the same way.

WORKS WITHOUT INTERNET: open apps, call, WhatsApp compose, flashlight, volume, time/date/battery, camera, lock screen,
close all apps, home/back/recents/notifications/screenshot, alarm and timer, wifi/bluetooth settings, local music, and chat (offline brain).
NEEDS INTERNET: YouTube/Spotify, sending the WhatsApp message itself, weather/news-type questions.

BRAINS: live questions (weather/news/score/price) use the online AI key when internet is on; everything else uses the on-phone brain, which also works offline.

SPEED: answers start speaking sentence-by-sentence while the model is still thinking; speech end is detected after about half a second. For the quickest answers use the FAST BRAIN (0.5B) button.

INCOMING CALLS: Riya reads out the caller's contact name, or the number digit by digit if it is not saved (works offline). Say 'answer' or 'reject'. Allow the Phone permissions when asked.

VOICE MATCH (only your voice)
- In the app, 'Voice Match' card: tap TRAIN MY VOICE and read the 5 sentences Riya says (quiet room, normal voice).
- After that Riya ignores other voices. If she rejects you, the screen shows the match score; train again in a quiet place. REMOVE deletes your voice.
- The GitHub build downloads the speaker model (vosk-model-spk-0.4) automatically.

TYPE BY VOICE
- Put the cursor in any text box (WhatsApp, mail, notes ...) and say: Riya, start typing. Then speak; Riya types your words with capitals, punctuation and spelling fixes.
- Say: send | new line | delete that | clear text | stop typing. Spoken punctuation works: comma, full stop, question mark.
- One sentence only: Riya, type I will be late today.
- Chats: 'open WhatsApp Ramu' or 'open WhatsApp Business Ramu' opens the chat; then speak your message and say 'send'.
- Needs Accessibility switched ON. For best accuracy use Google hearing (offline hearing OFF) and a Gemini key for smart auto-correct.

WHATSAPP CALLS
- 'Riya, open WhatsApp Business Ramu call'  -> normal WhatsApp voice call.
- 'Riya, open WhatsApp Ramu video call' / 'video call Ramu' / 'call Ramu on WhatsApp' -> video or voice call in WhatsApp or WhatsApp Business.
- Works best for contacts that are on WhatsApp (they have a call shortcut). Otherwise Riya opens the chat and taps the call button (needs Accessibility ON).

SEVERAL PEOPLE WITH THE SAME NAME
- 'Riya, open WhatsApp Rama video call' with contacts Rama, Ramya Krishna and Rama Reddy: Riya reads them numbered ('1, Rama. 2, Ramya Krishna. 3, Rama Reddy. Say the number to start the video call'). Say 'two' (or the name) and she does it. Say 'cancel' to stop.
- Names that sound alike (Rama / Ramya / Ramu) are all offered. Works for phone calls, WhatsApp / WhatsApp Business chats, voice calls, video calls and messages.
