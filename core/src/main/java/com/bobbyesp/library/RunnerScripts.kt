package com.bobbyesp.library

object RunnerScripts {

    /** Downloads tracks from `.spotdl` metadata files without touching Spotify. */
    val DOWNLOAD_RUNNER_SCRIPT = """

            import dataclasses
            import importlib.util
            import json
            import logging
            import re
            import sys

            INT_FIELDS = ("disc_number", "disc_count", "duration", "track_number", "tracks_count", "year")
            LIST_FIELDS = ("artists", "genres")
            STR_FIELDS = ("album_id", "copyright_text", "cover_url", "isrc", "name", "artist", "album_name", "album_artist", "date", "song_id", "publisher", "url")
            NAME_BYTES = 255
            PROVENANCE_TAG = "Spowlo (https://github.com/Eutalix/Spowlo)"


            def register_spotdl_package():
                '''Skip spotdl/__init__.py, which imports a web UI this build lacks.'''
                located = importlib.util.find_spec("spotdl")
                if located is None or not located.submodule_search_locations:
                    raise ImportError("spotdl is not installed")
                package = importlib.util.module_from_spec(
                    importlib.util.spec_from_loader("spotdl", loader=None, is_package=True)
                )
                package.__path__ = list(located.submodule_search_locations)
                sys.modules["spotdl"] = package


            def sanitize(entry, fields):
                data = {}
                for key, value in entry.items():
                    if key not in fields:
                        continue
                    if key in INT_FIELDS:
                        value = int(value or 0)
                    elif key in LIST_FIELDS:
                        value = list(value or [])
                    elif key in STR_FIELDS:
                        value = "" if value is None else str(value)
                    data[key] = value
                return data


            def parse_views(value):
                if isinstance(value, (int, float)):
                    return int(value)
                if not value or not isinstance(value, str):
                    return 0
                match = re.match(r"([\d.,]+)\s*([kmb]?)", value.strip().lower())
                if not match:
                    return 0
                number, unit = match.groups()
                multiplier = {"k": 1000, "m": 1000000, "b": 1000000000}.get(unit, 1)
                try:
                    return int(float(number.replace(",", "")) * multiplier)
                except ValueError:
                    return 0


            def patch_search_providers():
                patch_ytmusic()
                patch_youtube()


            def silence_dependency_warnings():
                try:
                    import warnings

                    from bs4 import MarkupResemblesLocatorWarning

                    warnings.filterwarnings("ignore", category=MarkupResemblesLocatorWarning)
                except Exception:
                    pass


            def patch_error_reporting():
                try:
                    from spotdl.providers.audio import base

                    # spotDL emits this generic warning on any failed download, QuickJS is bundled.
                    base.warn_if_deno_missing = lambda: None
                    logger = logging.getLogger("spotdl.providers.audio.base")
                    logger.setLevel(logging.DEBUG)
                    logger.addHandler(logging.StreamHandler(sys.stderr))
                except Exception as error:
                    print(f"Error reporting patch skipped: {error}", file=sys.stderr)


            def patch_lyrics_embedding():
                '''Keep timestamps in USLT: Android players ignore SYLT and only show USLT.'''
                try:
                    from spotdl.utils import metadata
                except Exception as error:
                    print(f"Lyrics patch skipped: {error}", file=sys.stderr)
                    return

                original = metadata.embed_lyrics

                def embed_lyrics(audio_file, song, encoding):
                    lyrics = song.lyrics
                    if encoding != "mp3" or not lyrics:
                        return original(audio_file, song, encoding)

                    lrc_lines = [
                        line
                        for line in lyrics.splitlines()[:5]
                        if line and metadata.LRC_REGEX.match(line)
                    ]
                    if not lrc_lines:
                        return original(audio_file, song, encoding)

                    audio_file.add(metadata.USLT(encoding=3, text=lyrics))
                    audio_file.add(
                        metadata.SYLT(
                            encoding=3,
                            text=metadata.parse_lrc_timestamps(lyrics),
                            format=2,
                            type=1,
                        )
                    )
                    return audio_file

                metadata.embed_lyrics = embed_lyrics


            def patch_provenance_tag():
                try:
                    from spotdl.download import downloader as downloader_module
                except Exception as error:
                    print(f"Provenance tag patch skipped: {error}", file=sys.stderr)
                    return

                original = downloader_module.embed_metadata

                def embed_metadata(*args, **kwargs):
                    result = original(*args, **kwargs)
                    output_file = kwargs.get("output_file", args[0] if args else None)
                    try:
                        tag_provenance(output_file)
                    except Exception as error:
                        print(f"Provenance tag skipped: {error}", file=sys.stderr)
                    return result

                downloader_module.embed_metadata = embed_metadata


            def tag_provenance(output_file):
                from pathlib import Path

                from mutagen._file import File
                from mutagen.id3 import ID3, TXXX
                from mutagen.mp4 import MP4
                from mutagen.wave import WAVE

                path = Path(output_file)

                if path.suffix == ".mp3":
                    audio = ID3(str(path))
                    audio.add(TXXX(encoding=3, desc="SPOWLO", text=[PROVENANCE_TAG]))
                    audio.save(v2_version=3)
                elif path.suffix == ".m4a":
                    audio = MP4(str(path))
                    audio["----:com.apple.iTunes:SPOWLO"] = [PROVENANCE_TAG.encode("utf-8")]
                    audio.save()
                elif path.suffix == ".wav":
                    audio = WAVE(str(path))
                    if audio.tags is None:
                        audio.add_tags()
                    audio.tags.add(TXXX(encoding=3, desc="SPOWLO", text=[PROVENANCE_TAG]))
                    audio.save()
                else:
                    audio = File(str(path))
                    if audio is None:
                        return
                    audio["SPOWLO"] = [PROVENANCE_TAG]
                    audio.save()


            def patch_filename_limit():
                '''Cap path components at the 255-byte name limit enforced by ext4/f2fs.'''
                try:
                    from spotdl.utils import formatter
                except Exception as error:
                    print(f"Filename limit patch skipped: {error}", file=sys.stderr)
                    return

                def shorten(name):
                    if len(name.encode("utf-8")) <= NAME_BYTES:
                        return name
                    stem, dot, extension = name.rpartition(".")
                    if not dot or len(extension.encode("utf-8")) > 16:
                        stem, suffix = name, ""
                    else:
                        suffix = "." + extension
                    budget = NAME_BYTES - len(suffix.encode("utf-8"))
                    stem = stem.encode("utf-8")[:budget].decode("utf-8", "ignore").rstrip(" .")
                    return (stem or "_") + suffix

                original = formatter.create_path_object

                def create_path_object(path_string):
                    path = original(path_string)
                    parts = [shorten(part) for part in path.parts]
                    if parts == list(path.parts):
                        return path
                    return type(path)(*parts)

                formatter.create_path_object = create_path_object


            def patch_ytmusic():
                try:
                    import ytmusicapi
                    from spotdl.providers.audio import ytmusic
                    from spotdl.providers.audio.base import ISRC_REGEX
                    from spotdl.types.result import Result
                    from spotdl.utils.formatter import parse_duration
                    from ytmusicapi import YTMusic
                except Exception as error:
                    print(f"YouTube Music search patch skipped: {error}")
                    return

                spotdl_upstream = ytmusic.YouTubeMusic.get_results

                def build_results(self, search_term, search_results):
                    is_isrc_result = ISRC_REGEX.search(search_term) is not None

                    results = []
                    for result in search_results or []:
                        if (
                            result is None
                            or result.get("videoId") is None
                            or result.get("artists") in [[], None]
                        ):
                            continue

                        results.append(
                            Result(
                                source=self.name,
                                url=(
                                    f'https://{"music" if result["resultType"] == "song" else "www"}'
                                    f".youtube.com/watch?v={result['videoId']}"
                                ),
                                verified=result.get("resultType") == "song",
                                name=result["title"],
                                result_id=result["videoId"],
                                author=result["artists"][0]["name"],
                                artists=tuple(map(lambda a: a["name"], result["artists"])),
                                duration=parse_duration(result.get("duration")),
                                isrc_search=is_isrc_result,
                                search_query=search_term,
                                explicit=result.get("isExplicit"),
                                views=parse_views(result.get("views")),
                                album=(
                                    result.get("album", {}).get("name")
                                    if result.get("album")
                                    else None
                                ),
                            )
                        )

                    return results

                # Without views, spotDL runs a full yt-dlp extraction per candidate.
                def ytmusic_results(self, search_term, log_search_failures=True, **kwargs):
                    search_results = []
                    for attempt in range(3):
                        search_results = self.client.search(search_term, **kwargs)
                        if search_results:
                            break
                        if attempt < 2:
                            print(
                                f"YouTube Music search returned nothing for {search_term!r} "
                                f"with {kwargs}, retrying with a new client"
                            )
                            self.client = YTMusic(language="en")

                    if not search_results and kwargs.get("filter"):
                        print(f"YouTube Music falling back to an unfiltered search for {search_term!r}")
                        search_results = self.client.search(search_term, limit=20)

                    try:
                        results = build_results(self, search_term, search_results)
                    except Exception as error:
                        print(
                            f"YouTube Music result mapping failed ({error}), "
                            "falling back to spotDL's implementation"
                        )
                        return spotdl_upstream(self, search_term, **kwargs)

                    if not results:
                        print(
                            f"YouTube Music found nothing usable for {search_term!r} with {kwargs} "
                            f"(ytmusicapi {getattr(ytmusicapi, '__version__', '?')})"
                        )

                    return results

                ytmusic.YouTubeMusic.get_results = ytmusic_results

                # The hardcoded German locale makes the songs filter return nothing.
                if hasattr(ytmusic.YouTubeMusic, "_create_client"):
                    ytmusic.YouTubeMusic._create_client = staticmethod(
                        lambda: YTMusic(language="en")
                    )
                else:
                    original_init = ytmusic.YouTubeMusic.__init__

                    def init(self, *args, **kwargs):
                        original_init(self, *args, **kwargs)
                        self.client = YTMusic(language="en")

                    ytmusic.YouTubeMusic.__init__ = init


            def patch_youtube():
                try:
                    from spotdl.providers.audio import youtube
                    from spotdl.types.result import Result
                    from yt_dlp import YoutubeDL
                except Exception as error:
                    print(f"YouTube search patch skipped: {error}")
                    return

                def youtube_results(self, search_term, *_args, **_kwargs):
                    options = dict(self.audio_handler.params)
                    options.pop("cookiefile", None)
                    options.update(skip_download=True, extract_flat="in_playlist")
                    with YoutubeDL(options) as ydl:
                        info = ydl.extract_info(f"ytsearch10:{search_term}", download=False)

                    results = []
                    for entry in (info or {}).get("entries") or []:
                        if not entry or not entry.get("id"):
                            continue
                        results.append(
                            Result(
                                source=self.name,
                                url=f"https://www.youtube.com/watch?v={entry['id']}",
                                verified=False,
                                name=entry.get("title") or "",
                                duration=entry.get("duration") or 0,
                                author=entry.get("uploader") or entry.get("channel") or "",
                                search_query=search_term,
                                views=entry.get("view_count") or 0,
                                result_id=entry["id"],
                            )
                        )
                    return results

                youtube.YouTube.get_results = youtube_results


            def patch_soundcloud():
                try:
                    import datetime

                    import dateutil.parser
                    import requests
                    from dacite import Config

                    from soundcloud import SoundCloud
                    from soundcloud.exceptions import ClientIDGenerationError
                    from soundcloud.resource.base import BaseData
                except Exception as error:
                    print(f"SoundCloud patch skipped: {error}", file=sys.stderr)
                    return

                def parse_datetime(value):
                    return None if value is None else dateutil.parser.isoparse(value)

                BaseData.dacite_config = Config(
                    type_hooks={datetime.datetime: parse_datetime},
                    cast=[tuple],
                    check_types=False,
                )

                script_regex = re.compile(
                    r'<script[^>]+src="(https://a-v2\.sndcdn\.com/assets/[^"]+\.js)"'
                )
                client_id_regex = re.compile(r'client_id\s*:\s*"([0-9a-zA-Z]{32})"')

                @classmethod
                def generate_client_id(cls):
                    with requests.Session() as session:
                        session.headers["User-Agent"] = cls._DEFAULT_USER_AGENT
                        home = session.get("https://soundcloud.com", timeout=30)
                        home.raise_for_status()
                        urls = script_regex.findall(home.text)
                        if not urls:
                            raise ClientIDGenerationError("No asset scripts found")
                        for url in reversed(urls):
                            try:
                                script = session.get(url, timeout=30)
                                script.raise_for_status()
                            except requests.RequestException:
                                continue
                            match = client_id_regex.search(script.text)
                            if match:
                                return match.group(1)
                    raise ClientIDGenerationError("Could not find client_id in any asset script")

                SoundCloud.generate_client_id = generate_client_id

                try:
                    from spotdl.providers.audio import soundcloud as provider
                except Exception:
                    return

                provider_init = provider.SoundCloud.__init__
                provider_results = provider.SoundCloud.get_results

                def soundcloud_init(self, *args, **kwargs):
                    try:
                        provider_init(self, *args, **kwargs)
                    except Exception as error:
                        print(f"SoundCloud unavailable: {error}", file=sys.stderr)
                        self.client = None

                def soundcloud_results(self, *args, **kwargs):
                    if self.client is None:
                        return []
                    return provider_results(self, *args, **kwargs)

                provider.SoundCloud.__init__ = soundcloud_init
                provider.SoundCloud.get_results = soundcloud_results


            def main():
                register_spotdl_package()
                silence_dependency_warnings()
                patch_search_providers()
                patch_error_reporting()
                patch_soundcloud()

                from spotdl.download.downloader import Downloader
                from spotdl.types.song import Song
                from spotdl.utils.arguments import parse_arguments
                from spotdl.utils.config import create_settings

                patch_filename_limit()
                patch_lyrics_embedding()
                patch_provenance_tag()

                arguments = parse_arguments()
                _, downloader_settings, _ = create_settings(arguments)

                fields = {field.name for field in dataclasses.fields(Song)}
                songs = []
                for path in arguments.query:
                    with open(path, "r", encoding="utf-8") as handle:
                        for entry in json.load(handle):
                            songs.append(Song(**sanitize(entry, fields)))

                if not songs:
                    print("No songs found in the metadata file.")
                    return 1

                downloader = Downloader(downloader_settings)
                downloader.download_multiple_songs(songs)

                errors = getattr(downloader, "errors", [])
                if errors:
                    details = "\n".join(errors[:20])
                    if len(errors) > 20:
                        details += f"\n... and {len(errors) - 20} more"
                    print(
                        f"{len(errors)} download(s) failed:\n{details}",
                        file=sys.stderr,
                    )
                    return 1

                return 0


            if __name__ == "__main__":
                sys.exit(main())
        """.trimIndent()

    /** Import-only stand-in, never instantiated on the `.spotdl` path. */
    val SPOTIPYFREE_SHIM = """

            class Spotify:
                def __init__(self, *args, **kwargs):
                    raise RuntimeError("SpotipyFree is unavailable, Spowlo resolves metadata natively.")
        """.trimIndent()

    /** Import-only stand-in, the kanji reading tables aren't bundled. */
    val PYKAKASI_SHIM = """

            class _Kakasi:
                def convert(self, text):
                    return [
                        {
                            "orig": text,
                            "kana": text,
                            "hira": text,
                            "hepburn": text,
                            "kunrei": text,
                            "passport": text,
                        }
                    ]


            def kakasi(*args, **kwargs):
                return _Kakasi()
        """.trimIndent()
}
