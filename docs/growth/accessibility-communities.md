# Blind and low-vision musicians: notes for posting

Phase 92, *Blind and low-vision musicians*. Notes for the owner, who submits and posts **in their own
words** and answers the replies. The ground rules, the order (one community a week or so) and *How to
answer questions* are in [communities.md](communities.md); this file adds what is different here.
Checked 2026-11-16.

**Why here:** a tuner that speaks well is rare, and blind players say the most about tuners: they
praise vibration and complain about noise (Phase 85's research). Their answers to the two questions
below shape the vibration guide and the high-contrast look.

**Tone:** practical and exact. Readers use screen readers, so: plain text, no emoji, no pictures
that carry meaning, links written out at the end, short paragraphs. Say what TalkBack actually says.
Be honest that you are sighted and tested it with TalkBack yourself; that is why you ask.

## What to say about Twangle (pick from it)
**TalkBack in the tuner**
- The reading in words, what to do first: "Tighten, E 2, 12 cents flat", "In tune, F sharp 2", "Play a string".
- It never floods you: on the phone a reading is said once its note has settled, about a second after the
  pluck, and the same string again is said shorter ("Tighten, 6 cents", "In tune").
- TalkBack's own voice isn't taken for a note: the microphone ignores what the screen reader says
  (and 0.4 s after), so a spoken reading can't set off the next one.
- The string buttons say "A 2", "selected" or "Locked"; hold one to hear its note ("Play A 2") and
  tune by ear. The instrument button says "Guitar, Standard" and opens the list of instruments and
  tunings.
- The strum check says how many strings are in tune ("4 of 6 in tune"); the pitch trail adds how the
  note runs ("E 2, 10 cents sharp, wavering").

**TalkBack in the tools**
- Metronome: the tempo ruler is a slider ("Tempo", one beat a minute a step), the meters in words
  ("Four-four time"), "Vibrate on the beat" a switch; Listen suggests your tempo.
- Chords: the chart is read string by string, from the thickest: "A 2 string, fret 3, finger 3, C".
  Scales: the neck the same way, every note named.
- Ear training: the answer buttons in words ("minor seventh", "5th").
- The metronome and the Practice tools work without the microphone; the permission screen says so.
- On the watch: the dial in words, "Tighten, A 2, 12 cents flat".

**The vibration guide** (Settings → *Without looking* → *Vibration guide*; on by itself while TalkBack is
on): while the tuner hears a string the phone taps, **one tap to tighten, two to loosen**, quicker as
the string gets close (from about every 0.7 s to every 0.3 s), and **one long buzz when it's in
tune**. The taps make no sound, so the tuner isn't disturbed; best felt with
the phone on your lap or in a pocket. The watch does the same on the wrist, with stronger, slower
taps. Explained on the website: https://klaboukes.github.io/help.html#without-looking

**The sound guide** (2.3.0; Settings → *Without looking* → *Sound guide*, off until turned on; the
phone only): a strobe you can hear: a soft low beat while the string is too low, a high one while it
is too high, slower as it gets close, coming to rest in a soft chord when it is in tune; *In-tune
chord* under the switch sets how long (short, 1 s, 2 s). (2.3.0 had two notes stepping up or
down and a bell.) While a beat sounds the tuner doesn't listen, and it filters the beats' notes out, so
it never tunes to its own sounds. Through the speaker or earbuds,
with the vibration guide or on its own. The sounds were picked for a blind guitarist's review and
can still change: https://klaboukes.github.io/sound-guide.html lets people hear the others and say
which they'd rather have.

**The high-contrast look** (Settings → *Look* → *High contrast*; on by itself when the phone's contrast
is set high, Android 14 and newer, or its high-contrast text is on): pure black and white with thicker lines, every text and
every line that means something at least 7:1, white on black or black on white with the phone's light
or dark. Every screen also works with text up to twice the normal size.

**The rest:** every feature free, no ads, no purchases, no account, no internet permission; 36
languages; guitar, bass, ukulele, violin, viola, cello, mandolin, banjo, chromatic. And the line on
how it's made: the code is written with Claude (an AI), to your design, and you test it on real
phones and a watch.

## The two questions (in every post)
Ask them plainly; what people answer goes to Claude, and adjusts the vibration guide and the look or
goes into [IDEAS.md](../../IDEAS.md).
1. **While you tune, what works best for you: speech, vibration, or sounds like ticks?** (Sounds are
   the hard one: the microphone hears them, so say whether you'd use them with earbuds.)
2. **For low-vision players: what does the high-contrast look lack?** Something too thin or small,
   or a place where you can't tell what's picked. (One known spot: the picked chord root in Practice
   is a grey fill with a thicker edge, not white.)

## Accessible Android (accessibleandroid.com): week 1
- **What it is:** a site of blind and visually impaired Android users with an app directory (picked by
  its editors), articles, reviews and Telegram and WhatsApp groups.
- **How to submit (read 2026-11-16):** *Suggest an app*, https://accessibleandroid.com/suggest-an-app/
  . **Developers may submit their own apps**; the site says it helps promote the app and its
  accessibility. An account is optional (it credits you as the author; use the same email). The form
  asks: your name and email, the app's name, a category (pick the closest, or *Not sure*), the Play
  link, a description, **accessibility and user comments** (required: is it usable, which screen
  reader you tested with, any known issues), the last tested app version (Settings → About) and
  Android version, and *Free*.
- **What to write in it (say it your way):** the description from the facts above, short; in the
  comments, honestly: you are the developer and sighted, you tested it with TalkBack yourself (name
  the phones and Android versions you used), the known spot above, and the two questions, so their reviewers know you want to hear back.
- **Opening of the description (say it your way):**
  > Twangle is a free guitar tuner (also bass, ukulele, violin and more) that speaks with TalkBack and
  > can guide you by vibration alone: one tap to tighten, two to loosen, a long buzz when you're in
  > tune. I'm the developer. The code is written with Claude, an AI, to my design, and I test it
  > with TalkBack on real phones.
- **Their groups:** fine to join and answer when someone asks about tuners; don't post an advert
  there unless the group's rules allow it.
- **Submitted 2026-11-16** by the owner through *Suggest an app*: category *Music and Audio apps*,
  Twangle 2.2.0, the description and accessibility comments from the facts above (with the known
  chord-root spot and the two questions), tested with TalkBack on the owner's phones. The watch app
  was left out (still in Google's review). Their editors review by hand; what they or their readers
  answer goes to Claude. The watch app is on Play since 2026-11-27, so a line on its vibration
  guide (tuning by feel alone, on the wrist) is now worth sending them.
- **Reviewed** (shared by the owner 2026-11-23): a blind guitarist's review on the site, warm. What
  works for them: the 12th-fret check (setting up their guitar's intonation without sighted help),
  clear labels everywhere, "Locked" on the string button telling them where they are, the
  metronome's meters and tap tempo, the accuracy. Their answer to question 1 is **sounds**: a tone
  gliding up for sharp and down for flat, a steady note in tune for a length they set; failing
  that, TalkBack saying tighten, loosen and in tune quicker. They felt the taps only with the phone
  laid against the guitar. One wish more: the guitar on a 6.35 mm to USB-C cable with the phone's
  sounds still on the phone. The sounds and the quicker speech are
  [ROADMAP.md](../../ROADMAP.md)'s Phase 94; the cable waits in [IDEAS.md](../../IDEAS.md), *A
  guitar on a cable*, for a cable to check with. Worth asking back: were the taps too weak with the
  phone on the lap or in a pocket, and would the sounds come from the phone's speaker or earbuds.
- **A second remark** (2026-11-23): with TalkBack, a swipe left from the Settings button lands on
  something announced as "Unlabeled", heading or control unknown. Phase 94's first item.
- **The rated note** (shared by the owner 2026-12-12; dated 4 December 2026, TalkBack, Android 17, a Pixel 10 Pro
  XL, the rating 5/5 → 4/5, "Mostly accessible"): first only the "Unlabeled" stop above, then edited with more. After a
  few days of use TalkBack said nothing helpful while tuning, even with the vibration guide off; it read the reading
  only when the focus moved away and back; "a series of tones would be better" (they point to GStrings). **Which
  version:** most likely 2.2.0. 2.3.0 reached players on 3 December (Play Console: live at 100 % that day), one day
  before the note, so the days of use and the "Unlabeled" stop, which 2.3.0 removed, were 2.2.0's; the tones are 2.3.0's
  sound guide. **What it changed** (2026-12-12, for the next release): the guide's taps and the in-tune buzz are media
  vibrations, no longer touch feedback, which the phone weakens or silences; the tuner keeps listening while TalkBack
  speaks into earbuds or headphones; the same string read again is said shorter ("Tighten, 6 cents", "In tune").
  **TalkBack speaking only after a focus change: found and fixed** (2026-12-12, on the owner's Galaxy S26, Android 17,
  Google's TalkBack 17.2, the reviewer's own TalkBack): TalkBack keeps quiet about changes on screen while an app
  records with Android's voice-recognition input, so a dictating user isn't talked over. Phones that don't offer the
  plain unprocessed input (the S26, very likely the reviewer's Pixel) gave the tuner voice recognition, and the reading
  was never announced, only read when the focus moved onto it; the Xiaomi offers unprocessed, which is why it spoke
  there. With a screen reader on, the tuner now asks for unprocessed first even where the phone doesn't offer it (the
  S26 records it as loud), and the reading's TalkBack line keeps one size, since its change of size made TalkBack say
  "Play a string" again after each pluck. Checked on the S26 and the Xiaomi. A phone that refuses unprocessed outright
  still keeps TalkBack quiet; the guides work there.
  **The directory entry** (the owner's own, "Published 17 November 2026") still says 2.2.0 and gives the reading as
  "E 2, 12 cents flat, tighten" with a 0.4 s wait: update it with the release.
- **Tell them** (Phase 94; rewritten 2026-12-20, with 2.5.0 on Play and the website published): a note to the
  reviewer, where the site lets you answer a review (a comment under it), else through its contact
  page, and to the editors, to bring the directory entry up to date (it names 2.2.0). It says what their
  review changed and asks three things; their answers go to Claude. Plain text, links at the end.
  **Say it your way:**
  > Hello, and thank you for your review of Twangle and for coming back to it. Much of version 2.5.0,
  > on Google Play now, comes from what you wrote.
  >
  > First, TalkBack staying silent while you tuned. Phones that give Twangle Android's voice
  > recognition microphone keep TalkBack quiet while the app listens. I found this on a Galaxy with
  > Android 17, and I think it is what you had on your Pixel. Twangle now asks for another microphone
  > input when a screen reader is on, so the reading should be spoken by itself. It is also shorter
  > when you pluck the same string again: "Tighten, 6 cents", then "In tune".
  >
  > Second, the sounds you asked for: Settings, Without looking, Sound guide (off until you turn it
  > on). You hear a soft low beat while the string is too low and a high one while it is too high. The
  > beats slow down as you get close and come to rest in a soft chord when the string is in tune. You
  > can set how long the chord sounds. With the sound guide on, TalkBack leaves the direction to the
  > sounds and says only which string to play and when it is in tune.
  >
  > Third, the vibration taps no longer depend on the phone's touch feedback setting, which could
  > weaken or silence them. With earbuds or headphones, the tuner keeps listening while TalkBack talks.
  >
  > Fourth, with TalkBack on, the tuner now takes you through the strings one at a time and says how
  > many are done. And the "Unlabeled" stop before the Settings button is gone.
  >
  > I also tried an electric guitar on a cable, through a USB audio interface. It tuned well with loud
  > music in the room, and TalkBack and the tones came out of the interface's headphone socket. I
  > haven't tried a plain jack to USB-C cable yet.
  >
  > I'm sighted, so I'd really like to know three things:
  > 1. Does TalkBack now say the reading by itself on your phone?
  > 2. Do the beats work for you, or would you rather have one of the other sounds on the page below?
  > 3. "In tune" now means within 2 cents. Can you get a string there by the taps, sounds and words
  > alone? Or would you rather have 5 cents count as in tune by itself while TalkBack is on? You can
  > try that now with Settings, Relaxed tuning.
  >
  > In case it is useful: Twangle is also on Wear OS watches, where it tunes without the phone, speaks
  > with TalkBack and taps on your wrist.
  >
  > The sounds to choose from: https://klaboukes.github.io/sound-guide.html
  > Everything for TalkBack and low vision: https://klaboukes.github.io/accessibility.html
- **For the editors, with it:** the entry names 2.2.0 and gives the reading as "E 2, 12 cents flat, tighten" with a
  0.4 second wait. In 2.5.0 TalkBack says what to do first, "Tighten, E 2, 12 cents flat", once the note has settled,
  about a second after the pluck.

## Blind Android Users: week 4
- **What it is:** a long-running podcast for blind and low-vision Android users, with a mailing list
  (https://groups.io/g/blindandroidusers), a Telegram group and a Facebook group.
- **The podcast:** its contact page (https://www.blindandroidusers.com/contact/) invites developers
  of apps for the visually impaired or of accessible mainstream apps to come on an episode and talk
  about their app. A short note there: what Twangle is, the vibration guide, that you're the
  developer, how it's made, that you'd be glad to come on or just send it for them to try.
- **The mailing list:** its rules couldn't be read from here; after joining, read the group's
  guidelines and a few days of posts before one short post with the two questions.
- **Opening (say it your way):**
  > Hi all, I'm the developer of Twangle, a free Android tuner for guitar, bass, ukulele and more. It
  > reads the note through TalkBack without talking over the string, and has a vibration guide: one
  > tap to tighten, two to loosen, a long buzz when in tune. I'm sighted and tested it with TalkBack
  > myself, so I'd really like to hear from people who use it every day. (The code is written with
  > Claude, an AI, to my design.)

## r/Blind (ask the moderators first): week 11
- **Rules:** not found (Reddit blocks Claude's tools; see [communities.md](communities.md)). Ask the
  moderators first with the message in *Asking the moderators first*; post only on a yes, with the
  two questions, as a question to the community rather than an announcement.

## Bartiméus and Connect2Music (in Dutch): can go now
Looked up 2026-12-15. It waited for 2.5.0 and for the website with the Accessibility page the draft links; both
are live since 2026-12-20.

- **What to ask for:** one small thing that is easy to forward: someone blind or low-vision who plays a
  string instrument and would try Twangle for half an hour. They can't be expected to share clients'
  contact details, so ask them to pass the message on.
- **Bartiméus** (https://bartimeus.nl/): the Dutch organisation for people with a visual impairment.
  General address info@bartimeus.nl (https://bartimeus.nl/contact). No tester panel and nothing on
  music found on the pages read.
- **Connect2Music** (http://nieuw.connect2music.nl/): a Dutch foundation that helps blind and low-vision
  people make music, perhaps the better fit. Its contact page has the board's addresses and a form:
  http://nieuw.connect2music.nl/contact/ . Nothing on guitar or tuners found on the pages read.
- **Stichting Accessibility** (https://www.accessibility.nl/), part of Bartiméus, audits websites and
  apps, mainly for organisations; no prices found. Skip it unless Bartiméus points there.
- **At a visit:** bring a phone of your own with Twangle and TalkBack on (many blind people use an
  iPhone). Let them tune without explaining anything first, note where they hesitate, and ask which
  they'd keep using: speech, taps or sounds. The notes go to Claude.
- **Draft for Bartiméus (say it your way):**
  > Onderwerp: Wie speelt gitaar en wil een gratis stemapp voor gitaar uitproberen?
  >
  > Hallo,
  >
  > [Eigen openingszin.] Ik maak in mijn vrije tijd Twangle, een gratis app voor Android om een gitaar of
  > ander snaarinstrument te stemmen. Er zit geen reclame in en je hebt geen account nodig.
  >
  > Je kunt ermee stemmen zonder op het scherm te kijken: met TalkBack, op gevoel (één tik voor
  > strakker, twee voor losser) of op geluid. Ik ben zelf ziend en test dat zo goed als ik kan, maar ik
  > weet niet hoe het is voor iemand die er echt van afhankelijk is.
  >
  > Kennen jullie iemand die blind of slechtziend is, een snaarinstrument speelt en de app een half
  > uurtje wil uitproberen? Dat mag een cliënt zijn, maar ook een collega. Ik kom graag langs en neem een
  > telefoon mee, maar zelf proberen en mij mailen kan ook. Jullie mogen dit bericht gerust doorsturen.
  >
  > Voor de volledigheid: de code schrijf ik met hulp van AI (Claude). Het ontwerp en het testen doe ik
  > zelf.
  >
  > Meer over de toegankelijkheid: https://klaboukes.github.io/nl/accessibility.html
  > De app: https://play.google.com/store/apps/details?id=io.github.klaboukes.twangle
  >
  > Alvast bedankt,
  > [naam]
- **For Connect2Music:** the same, with an opening line of its own and asking about "jullie muzikanten"
  instead of clients and colleagues.

## Later, if the others went well
- **Blind Musicians** (Google Group, blind-musicians-list@googlegroups.com): for blind and visually
  impaired musicians; its activity and rules couldn't be seen from here, so read some posts first.
- **MIDI-MAG** (the American Council of the Blind's music-technology list, on FreeLists;
  subscribe by mail to midimag-request@freelists.org): music technology for blind musicians.

## Skipped
- **AppleVis:** for Apple users; its directory is iOS apps and doesn't let developers submit their
  own. Its small Android forum is no place for a post.
