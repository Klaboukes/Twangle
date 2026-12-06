# Where players ask: notes for posting

Phase 92, *Where players ask*. Notes for the owner, who writes and posts **in their own words**, one
community about every week, and answers the replies. Blind and low-vision players have their own
notes: [accessibility-communities.md](accessibility-communities.md).

**Why in your own words:** communities spot and dislike AI-written posts (F-Droid's forum says so
outright, [f-droid.md](f-droid.md)), and a post that reads like an advert is removed. The example
openings below are only a starting point, in that community's tone. **Say it your way.**

**Checked 2026-11-16.** Reddit blocks Claude's tools (its pages and its API both answered with a
bot check), so the Reddit rules below come from search results, mirrors and rule-summary sites, and
some are a year or more old. **Before each Reddit post, read the community's rules yourself**
(desktop: the sidebar; the app: *About* → *Rules*), and if they don't clearly allow a developer's
post, send the moderators the short message under *Asking the moderators first*. The forum rules
were read on the forums themselves.

## Standing out (checked 2026-11-27)
**What's out there:** a wave of new tuners from solo developers, many made with AI, posted on Reddit
every week (the owner's search of the past week, 2026-11-27, found mostly these, one even named
*Twangy*). Nearly all lead with the same two things: "free, no ads, no account" and "I got fed up
with tuners full of ads, so I built my own". Play also has at least four other Wear OS tuners that
listen with the watch's own microphone (Tuner Wear, Guitar Tuner Simple Pro, Perfect Tuner for
Watch, Chromatic Tuner). So "free with no ads" and "runs on the watch" are now what every post
says, not news. They stay true and go in every post, but **in the last lines, not as the lead.**

**Lead with one thing a player can do with Twangle,** picked for that community:

| Community | Lead with | Then, in a line |
|---|---|---|
| Wear OS | Tuning by feel: the watch taps your wrist (one tap tighten, two loosen, quicker as it gets close, a long buzz in tune), so you tune without looking; and a metronome that taps the beat on your wrist | Runs on the watch alone; tile and watch-face shortcut |
| Blind and low-vision players | TalkBack says what to do first ("Tighten, E 2, 12 cents flat") without talking over the string; the 12th-fret check, which a blind guitarist used to set up their own guitar | The vibration guide, on the phone and the watch |
| Bass | Built to read down to a 5-string's low B, and asking them how it does | Lowered tunings (B standard) |
| Guitar | The 12th-fret intonation check, and the pitch trail (bends and vibrato drawn as a line) | Alternate and lowered tunings |
| Ukulele | High G, low G and baritone; hold a string to hear its note and tune by ear | Ukulele chord charts |
| Privacy (answers only) | No internet permission: here it *is* the lead | Exodus report, public code |

Not as a lead: the strum check (the owner isn't yet sure enough of it in real use; mention it, with
its pale-string caveat, only where it fits), and "it says which way to turn" (every tuner shows flat
or sharp).

**Don't tell the "fed up with ads" story.** It's everyone's. If you tell why you made it, tell the
part that's yours (a feature you wanted for your own playing).

**Show it, don't claim it.** A 10–20 second clip, filmed with a second phone, says more than any
list: the watch tapping your wrist while you turn a peg, TalkBack speaking a reading, the pitch
trail drawing a bend. Where the community allows media in a text post, put it in; otherwise
screenshots. No music in the background but your own playing.

**Staying power is the quiet difference.** Most of this wave will stop being updated within months.
One line that shows Twangle isn't a weekend project is worth more than a feature: public code,
36 languages, tests on real recorded plucks, and how often it's updated (six versions from
2 to 20 November 2026; ask Claude for the current count before saying a number).

**Timing:** before posting, look at the community's *New* for the past week or two. If another tuner
was posted there, wait a week or two; readers and moderators tire of them. Never reply in another
developer's launch post about Twangle.

**If someone mixes up the names** (Twangy and others): say plainly it's Twangle, with an L, a
different app by a different developer; nothing about the other.

## The ground rules (every community)
- **Say "I'm the developer"** in the first lines. Never post as if you were a happy user.
- **One honest line on how it's made**, in every post: the code is written with Claude (an AI), to
  your design and decisions, and you test it on real phones (and a watch) with a real guitar.
- **The safe claim:** every feature free, no ads, no purchases, no account, and no internet
  permission. Not "the only free tuner without ads", not "the best", not "the most accurate". It
  goes in the last lines, after the lead (*Standing out*). Never "the only one with" a feature
  either, even where Claude found no other.
- **No other app named**, compared or criticised, not even "unlike the big tuners". If someone else
  names one, answer about Twangle only.
- **No asking for ratings or upvotes**, and nothing offered for either. "Feedback welcome" is fine.
  Never ask friends to upvote, and never post from a second account.
- **One post per community.** No cross-posting the same text the same day; Reddit's filters see
  identical text in several places as spam.
- **A text post, not a bare link.** The Play link goes at the end of the text.
- **Stay for the first few hours** to answer (see *How to answer questions*).
- **A new Reddit account** gets filtered by many communities' automatic rules. If yours is new or
  quiet, comment normally in the community for a couple of weeks first.

## The facts to pick from
Pick the 3–5 that fit the community (each section below says which). The first four are the ones
that set Twangle apart (*Standing out*); the rest are what most tuners say too.
- **Tune by feel:** the vibration guide taps one for tighten, two for loosen, quicker as the note
  gets close, then one long buzz in tune; on the phone and the watch.
- **The watch** (on Play since 2026-11-27, Phase 88): the tuner with the vibration guide on your
  wrist, and, a swipe left, a metronome that taps the beat on your wrist (the first beat stronger),
  set with the bezel or crown; runs on the watch alone with its own microphone; a tile and a
  watch-face shortcut.
- **TalkBack** says what to do first ("Tighten, E 2, 12 cents flat"), never over the string; large
  text, a high-contrast look; a blind guitarist reviewed it warmly on Accessible Android
  ([accessibility notes](accessibility-communities.md)).
- **Tools:** 12th-fret intonation check, pitch trail (bends, vibrato), hold a string to hear its
  note, strum check (strum all strings at once, see which are off; not as a lead).
- A guitar tuner for Android that also tunes bass (4 and 5 strings, down to the low B), ukulele
  (baritone too), violin, viola, cello, mandolin and 5-string banjo, 7-, 8- and 12-string guitar,
  and a chromatic mode for anything else.
- Within a cent on test signals (not "precise to a cent": on recordings of a real guitar the
  release after 2.3.0 reads within 2 cents of a simulated strobe tuner, one guitar and one phone so
  far; Phase 97). Drop D, half and full step down, DADGAD, open tunings, any tuning lowered by ½
  to 2½ steps, and your own tunings.
- A metronome (30–250, tap tempo, clicks between the beats, a speed trainer), chord charts and
  scales for your tuning, a capo helper and ear training. In 36 languages.
- Every feature free: no ads, no purchases, no account, no tracking, and **no internet permission**,
  so it can't send anything anywhere. The sound is analysed live and never recorded.
- The code is public under GPL 3 (GitHub `Klaboukes/Twangle`); updated often (ask Claude for the
  current count of versions).
- Links: Play https://play.google.com/store/apps/details?id=io.github.klaboukes.twangle ,
  website https://klaboukes.github.io/ .

## The order (one a week or so, best first)
Best first means: most clearly allowed, then the biggest fit for the effort.

| Week | Where | Why here |
|---|---|---|
| 1 | Accessible Android, the app directory ([accessibility notes](accessibility-communities.md)); submitted 2026-11-16 | Developers may submit their own app; a tuner that speaks is rare |
| 2 | r/droidappshowcase (where r/androidapps sends developers) | Made for developers' posts |
| 3 | r/WearOS (the watch app is on Play since 2026-11-27) | Free apps may be posted, with a template; other watch tuners exist, so lead with tuning by feel and the wrist metronome |
| 4 | Blind Android Users: mailing list, and the podcast's contact form ([accessibility notes](accessibility-communities.md)) | Invites developers of accessible apps |
| 5 | Guitarristas.info, *Informática, hardware, software y grabación* (Spanish) | Members post their own apps there |
| 6 | Musiker-Board, *Softwareprojekte der User* (German) | The board's own place for members' software |
| 7 | r/Bass, after the moderators say yes | Bass players need the low B; rules unclear |
| 8 | r/ukulele, after the moderators say yes | Small, friendly; rules unclear |
| 9 | r/guitar, after the moderators say yes | The biggest, and where the flood of tuner posts is worst; rules unclear, so ask first |
| 10 | Audiofanzine, *Autres applis* for phones (French) | Developers post apps there |
| 11 | r/Blind, after the moderators say yes ([accessibility notes](accessibility-communities.md)) | Rules not found |
| any week | Answers in "which tuner app?" threads | Only when one comes up |
| never a post | r/privacy, guitariste.com, violao.org | Promotion not allowed (answers only) |

Where the moderators say no, skip it and go on to the next; never post anyway.

## Asking the moderators first
For a community whose rules don't clearly allow it (Reddit: *Message the mods* in the sidebar or
*About*). Say it your way, for example:
> Hi, I'm the developer of Twangle, a guitar tuner for Android [one line on what it does for this
> community, from *Standing out*]. It's free, with no ads, no purchases, no account and no internet
> permission. Would a single text post about it be OK here, and if so, is there a day, thread or
> flair you'd like me to use? Happy to skip it if not. Thanks!

Moderators see a tuner post every week now, so the line on what it does for their members is what
makes this message different from the others.

---

## r/droidappshowcase (instead of r/androidapps)
- **Rules (2026-11-16):** r/androidapps rewrote its rules on 2026-03-22 and sends self-promotion,
  tester requests and app feedback to **r/droidappshowcase** (a launch-marketing article and a rules
  summary site; not read on Reddit itself). r/droidappshowcase is made for developers: reportedly one
  app post a week, an account at least a day old with a little karma and a verified email, a store
  link (not an APK), its suggested template, and **a title that says what the app does** ("I built an
  app" is removed). Read its sidebar and template before posting. Don't post in r/androidapps itself.
- **The audience:** Android enthusiasts who try apps; they care about permissions, no ads, size,
  Material You, and whether the developer listens.
- **Say:** lead with tuning by feel and the watch app (the wrist that taps); then the instruments,
  the metronome, TalkBack and 36 languages; last, no ads, no purchases, no account, no internet
  permission, GPL 3 on GitHub; how it's made.
- **Don't say:** "best", "only"; anything about other tuners.
- **Title idea** (it must say what the app does): "Twangle: a guitar tuner you can use by feel,
  with a Wear OS app that taps your wrist"
- **Opening (say it your way):**
  > I'm the developer. Twangle is a guitar tuner for Android (bass, ukulele, violin and more too)
  > that you can use without looking: it taps once to tighten, twice to loosen, and buzzes when the
  > string is in tune. On a Wear OS watch it does that on your wrist, and the watch has a metronome
  > that taps the beat too. Every feature is free, no ads, no account, and it doesn't even have the
  > internet permission. Full disclosure on how it's made: the code is written with Claude, an AI,
  > to my design, and I test every version on real phones with a real guitar.

## r/WearOS
- **Rules (2026-11-16):** a moderator post of October 2024 says free apps may already be posted
  freely; an announcement of February 2025 asks app posts to use a template (the app's name, a short
  description of its features, its cost) and added flairs (*Free*, *Free with ads*, *Testers wanted*
  and the paid ones). Both seen through mirrors; check the sidebar. Use the *Free* flair and the
  template.
- **Before posting:** the watch app is on Play since 2026-11-27 (2.2.1, after Google's Wear OS
  review turned 2.2.0 down on 2026-11-20 and approved 2.2.1). Check once on the watch's own Play
  Store that searching Twangle finds it, then post.
- **The audience:** owners of Wear OS watches looking for apps that run on the watch itself; they
  ask whether it needs the phone, about battery, tiles and complications. Several watch tuners that
  listen with the watch's own mic are on Play already (*Standing out*), so "runs on the watch" is
  what they expect, not the news.
- **Say, in this order:** tuning by feel (the vibration guide on your wrist: one tap tighten, two
  loosen, quicker as it gets close, a long buzz in tune, so your eyes stay on the guitar); swipe
  left for a metronome that taps the beat on your wrist, the first beat stronger, turned with the
  bezel or crown, stopping by itself after 30 minutes untouched; then: runs on the watch alone with
  its own microphone, a tile and a watch-face shortcut, it lets go of the microphone the moment the
  screen dims. Last: free, no ads, no internet permission; Wear OS 3 or newer; how it's made.
- **Show it:** a short clip of the watch on your wrist while you turn a peg, the taps slowing to the
  long buzz, is the post's best part, if the sidebar allows media.
- **Don't say:** battery figures you haven't measured; watches you haven't tried (you tested on a
  Galaxy Watch 5).
- **Opening (say it your way):**
  > I'm the developer of Twangle, a tuner for Wear OS you can use without looking: while you tune,
  > it taps your wrist, once to tighten, twice to loosen, faster as you get close, then one long
  > buzz when the string is in tune. Swipe left and it's a metronome that taps the beat on your
  > wrist, set with the bezel. It runs on the watch alone. Free, no ads, no account. The code is
  > written with Claude (an AI) to my design; I tested it on my Galaxy Watch 5.

## r/Bass (ask the moderators first)
- **Rules (2026-11-16):** r/Bass's own rules weren't found. Its sister community r/BassGuitar asks
  for no excessive self-promotion and calls out people who post the same thing across all the bass
  communities without taking part otherwise. So: ask r/Bass's moderators first, post in one bass
  community only, and stay to talk.
- **The audience:** bassists, many on 5-strings; they care whether a phone hears the low B and E
  at all, and about drop tunings.
- **Say:** made to read down to a 5-string's low B (B0; within a cent on test signals); bass 4 and
  5 strings, any tuning lowered by ½ to 2½ steps (e.g. B standard), your own tunings; the metronome
  with clicks between the beats and a speed trainer; no ads, no internet permission; how it's made.
- **Be honest:** you haven't tuned a real 5-string with it yet (an open owner check), so ask them how
  it does on their low strings; that is a good reason for the post anyway.
- **Don't say:** that it beats a clip-on or a pedal tuner.
- **Opening (say it your way):**
  > Bass players, I'm the developer of a free tuner for Android and I'd like to know how it does on
  > your low strings. It's built to read down to the low B of a five-string, but I don't own one, so
  > tell me if it struggles. No ads, no internet permission. Fair warning: the code is written with Claude, an AI, to my design, and I test it on
  > real phones.

## r/ukulele (ask the moderators first)
- **Rules (2026-11-16):** not found; ask the moderators first.
- **The audience:** many beginners and casual players, very friendly; they care about simple, about
  low G versus high G, baritone, and chords.
- **Say:** ukulele standard, low G and baritone; hold a string to hear its note and tune by ear;
  chord charts and scales for the ukulele; chord name (strum a chord and see its name); free, no ads;
  how it's made.
- **Opening (say it your way):**
  > Hi all, I'm the developer of Twangle, a free tuner for Android that knows high G, low G and
  > baritone ukes, and has ukulele chord charts too. No ads or purchases. I'm open about how it's
  > made: the code is written with Claude (an AI) to my design, and I test it on real phones.

## r/guitar (ask the moderators first)
- **Rules (2026-11-16):** a rule-summary site (checked October 2026) found no clear written rule on
  promotion or links, and other summaries say posting your own product gets removed while answering
  without a link is welcome. So: **ask the moderators first**; if they say no or don't answer, only
  answer "which tuner app?" threads (below).
- **The audience:** every level of player; quick to call out adverts; they like a story and an
  honest maker.
- **Say:** lead with the 12th-fret intonation check (play the open string, then the 12th fret, and
  it says whether to move the saddle) or the pitch trail (your bends and vibrato drawn as a line), the
  one you use yourself; alternate tunings and lowering; last, no ads, no account, no internet
  permission; how it's made. The "a tuner that's simply a tuner" story is every post's story here
  (*Standing out*); skip it unless you have your own.
- **Don't say:** anything that sounds like a list of features; keep it to two or three.
- **Opening (say it your way):**
  > I'm the developer of Twangle, an Android tuner. The part I use most besides tuning is the
  > 12th-fret check: play the open string, then the 12th fret, and it tells you whether your
  > intonation is off, which way to move the saddle and about how many millimetres. It's free with no ads, and it can't even go
  > online. The code is written with Claude (an AI) to my design; I test every version with my own
  > guitar.

## r/privacy (no post: answers only)
- **Rules (2026-11-16):** self-promotion is restricted. One rules site quotes a rule (R13) that puts
  posts about apps on hold, open-source apps included, because of a flood of app promotion, and a
  general ban on advertising products; another says promotion only with the moderators' permission.
  So **don't post Twangle there.**
- **Instead:** answer only where someone asks for a privacy-friendly tuner or music app, or about
  apps that ask for more than they need, with the short answer below. Twangle's case is easy to
  check: the Play page's permissions list, the public code, and the
  [Exodus Privacy report](https://reports.exodus-privacy.eu.org/en/reports/io.github.klaboukes.twangle/latest/)
  (0 trackers, no internet; 2026-11-25).
- **Short answer (say it your way):**
  > Disclosure, I'm its developer: Twangle (guitar tuner, Android) has no internet permission at
  > all, so the mic audio can't leave the phone; no ads or analytics either, and the code is public
  > (GPL 3). The code is written with Claude to my design, if that matters to you.

## Musiker-Board (German), *Softwareprojekte der User*
- **Rules (read 2026-11-16, the board's *Werbung im Musiker-Board*):** software members made is
  welcome; *Softwareprojekte der User* is "die erste Anlaufstelle" for ideas, betas and finished
  products, free or not. Links placed only to advertise are removed; advertising not agreed with the
  board is forbidden, also for private users. So: one thread in *Softwareprojekte der User*, nowhere
  else, and be open that you made it.
- **The audience:** Germany's biggest musicians' board (now with Thomann); thorough, technical,
  sceptical; they ask how it measures and how exact it is, and value *Datenschutz*.
- **Say:** *Stimmgerät* for guitar, bass, ukulele, violin and more, chromatic too; within a cent
  on test signals (YIN, about 47 readings a second; they ask how exact it is, so give what is
  measured, as *The facts to pick from* has it, never "cent-precise"); no ads, no account, no
  internet permission (*keine Internetberechtigung*); German app with H for B if you like (*Notennamen mit H*); the 12th-fret
  check (*Bundreinheit*); how it's made.
- **Opening (in German, say it your way):**
  > Hallo zusammen, ich bin der Entwickler von Twangle, einem kostenlosen Stimmgerät für Android
  > (Gitarre, Bass, Ukulele, Geige und mehr). Keine Werbung, kein Konto, und die App hat nicht
  > einmal die Internetberechtigung. Offen gesagt: Den Code schreibt Claude, eine KI, nach meinem
  > Entwurf; ich teste jede Version selbst auf echten Handys.

## Guitarristas.info (Spanish)
- **Rules (read 2026-11-16):** the forum lists no written rules on promotion; in *Informática,
  hardware, software y grabación* members post their own apps and websites ("App para Guitarristas",
  a web for left-handed practice) and a pinned thread collects free software for guitarists
  (*Compilación de software libre o gratuito para guitarristas*). So: one thread there, or a reply
  in the pinned compilation, not both the same week.
- **The audience:** Spain and Latin America; friendly, practical, many learners.
- **Say:** *afinador* for guitar, bass, ukulele and more; *gratis de verdad*: no ads, no purchases,
  no account, no internet permission; the app in Spanish with Do Re Mi note names; the metronome,
  chord charts and scales; how it's made.
- **Opening (in Spanish, say it your way):**
  > Hola, soy el desarrollador de Twangle, un afinador gratuito para Android (guitarra, bajo,
  > ukelele, violín y más). Sin anuncios, sin cuenta y sin permiso de internet. Para ser sincero: el
  > código lo escribe Claude, una IA, según mi diseño, y pruebo cada versión en móviles reales.

## Audiofanzine (French)
- **Rules (2026-11-16):** the forum's charter wasn't readable from here; developers do post their
  apps in *MAO mobiles & tablettes → Applis pour mobile/tablette → Autres applis* (one in July 2026
  got views but no replies). Read the *charte* linked in the forum before posting.
- **Not guitariste.com:** its terms forbid advertising and self-promotion outside paid *Sujets
  Pro*; answer questions there only when asked, without a link unless someone asks for one.
- **The audience:** home-studio and gear people; technical; they ask about precision and latency.
- **Say:** *accordeur* for guitar, bass, ukulele and more, within a cent on test signals; strobe and needle meters;
  no ads, no account, no internet permission; the app in French with Do Ré Mi; how it's made.
- **Opening (in French, say it your way):**
  > Bonjour, je suis le développeur de Twangle, un accordeur gratuit pour Android (guitare, basse,
  > ukulélé, violon et d'autres). Pas de pub, pas de compte, et l'appli n'a même pas la permission
  > d'accéder à internet. Pour être transparent : le code est écrit par Claude, une IA, selon ma
  > conception, et je teste chaque version sur de vrais téléphones.

## Brazilian Portuguese: answers only
- **Violão.org** (the big Brazilian forum, classical guitar mostly; read 2026-11-16): rule 5 says it
  isn't a commercial space and disguised ads are deleted, and it has no section for apps. So no post;
  answer only where someone asks about an *afinador* app.
- **r/violao:** rules not found; ask the moderators first, as above.
- **Short answer (in Portuguese, say it your way):**
  > Sou o desenvolvedor, então fica o aviso: o Twangle é um afinador gratuito para Android, sem
  > anúncios, sem conta e sem permissão de internet. O código é escrito pelo Claude, uma IA, a
  > partir do meu projeto, e eu testo em celulares de verdade.

## Dutch
The Dutch scene is small, and you know it best. Gitaarnet's forum answered with a database error on
2026-11-16. If you find a forum with a place for members' projects, the same notes apply:
> Hoi, ik ben de maker van Twangle, een gratis stemapp voor Android (gitaar, bas, ukelele, viool en
> meer). Geen reclame, geen account, en de app mag niet eens het internet op. Eerlijk is eerlijk:
> de code schrijft Claude, een AI, naar mijn ontwerp, en ik test elke versie op echte telefoons.

---

## "Which tuner app do you use?" threads
These come up again and again in r/guitar, r/Bass, r/ukulele, r/guitarlessons, r/acousticguitar and
the forums. Answering one is fine when it fits; it's how most people find apps there.

**Finding them without spamming:**
- Search the community for *tuner app* or *tuner*, sorted by *New*, about once a week; or search the
  web for `tuner app site:reddit.com` limited to the past week. Most of what that finds now is other
  developers' launch posts (2026-11-27): skip those, and look for players' questions (*which tuner*,
  *tuner recommendation*, *tune without looking*, *intonation app*).
- Answer only threads where someone **asks** for a tuner app, and only recent ones (a few days old,
  never months).
- One or two answers a week at most, each written fresh for that question. Identical comments in
  several threads look like a bot and get removed.
- Answer their question first (what to look for in a tuner), then mention Twangle with "I'm the
  developer". Put the link only if the community allows links and they'd want it.
- If others have already answered well, leave it.

**Short answers (2–3 sentences, rewrite each time):** answer what they asked with the one thing
Twangle does for it; "free, no ads" comes after (*Standing out*).
- *General:* "Disclosure: I'm the developer of Twangle, an Android tuner. Besides standard and
  alternate tunings it checks your intonation at the 12th fret, and it can tap the phone (or a Wear
  OS watch) once to tighten and twice to loosen, so you can tune without looking. Free, no ads, no
  internet permission; the code is written with Claude (an AI) to my design, and I test it on real
  phones."
- *Bass:* "I'm the developer, so I'm biased: Twangle (Android, free, no ads) does 4- and 5-string bass,
  with drop and lowered tunings. Its code is written with Claude to my design; I test it on
  real phones."
- *Ukulele / beginners:* "I'm the developer of Twangle (Android, free, no ads). It knows high G, low
  G and baritone, and you can hold a string to hear its note and tune by ear. The code is written
  with Claude, an AI, to my design."
- *On a watch:* "Disclosure, I'm the developer: Twangle's Wear OS tuner taps your wrist, once to
  tighten and twice to loosen, so you can tune without looking, and it has a metronome that taps the
  beat. It runs on the watch alone, free and without ads. The code is written with Claude to my
  design; I tested it on a Galaxy Watch 5."

## How to answer questions
- **Be there the first few hours** after a post; most questions come early. Thank people for
  trying it.
- **Answer short and plain**, in the thread's language. If you don't know, say you'll check, and
  bring the question to Claude for the facts behind it; then answer in your own words.
- **A bug:** thank them, ask for the phone model, the Android version and what they did; tell Claude,
  who puts it in the roadmap. Don't promise a date.
- **A feature wish:** "Thanks, noted." It goes into [IDEAS.md](../../IDEAS.md) only if it fits
  (useful, not advanced); no promises.
- **"Is this AI slop?" or criticism of AI-written code:** stay calm and open: you design it, decide
  every change, and test it on real phones with a real guitar; the code and the rules it's written
  by are public (CLAUDE.md). Don't argue; one reply is enough.
- **"How does it make money?"** It doesn't, and it won't show ads or sell anything (free forever,
  README).
- **"iPhone?"** Android (and Wear OS) only.
- **Another app named:** talk only about Twangle; never put the other app down.
- **Rude or off-topic:** don't answer. Never delete your post because of one bad reply.
- **Never** ask for ratings, upvotes or reviews, and never reward them.
