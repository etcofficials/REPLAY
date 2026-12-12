# ETC Music project documentation

ETC Music is ETC Labs' music player for Android. It started life as a fork of
[Mochy Music](https://github.com/realidkroo/mochy-music) by realidkroo and is distributed under the same GPL-3.0 licence.
Phase one is a faithful copy of Mochy with ETC Music's identity, plus the migration, account, cloud and Discord work
below. ETC Labs' own features and design changes come later.

| Document | What's in it |
|---|---|
| [BUILD.md](BUILD.md) | Requirements, `local.properties`, building and installing, re-applying the rebrand after upstream merges |
| [CHANGES.md](CHANGES.md) | Every file and module ETC Labs changed, and what was deliberately left alone |
| [PROVIDERS.md](PROVIDERS.md) | Every music, lyrics, artwork and metadata provider, where it lives, and what it needs |
| [MIGRATION.md](MIGRATION.md) | Why ETC Music can't update Mochy in place, and how a Mochy library moves over |
| [CLOUD.md](CLOUD.md) | ETC Account (Google sign-in) and ETC Cloud sync: design, privacy, backend setup |
| [DISCORD.md](DISCORD.md) | Discord status: how it works, what changed, privacy switches, setting up ETC Music's Discord app |
| [STATUS.md](STATUS.md) | What has been built and verified, what hasn't, known issues |

Repository layout for ETC Labs additions:

```
app/src/main/kotlin/com/mochyy/mochymusic/etc/   ETC code (brand, migration, account, cloud sync)
app/src/main/res/values/etc_strings.xml          ETC strings
supabase/                                        ETC Cloud database schema and Edge Function
tools/etc-rebrand/                               scripts that apply and check the rebrand
docs/etc/                                        this documentation
NOTICE                                           licence, credits and modification notice
```
