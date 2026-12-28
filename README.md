# Kinopolka

Плеер для Android TV, который показывает собственную коллекцию фильмов и сериалов с дисков, подключённых к приставке. Файлы он только читает: ничего не удаляет, не переименовывает и не дописывает.

- Описания, постеры и рейтинги берёт из открытых дополнений Stremio, ключи не нужны. Без интернета фильмы тоже играют.
- Помнит место остановки, звуковую дорожку и субтитры.
- Сам предлагает новую версию, когда она появляется в разделе [Releases](https://github.com/bogora/Kinopolka/releases).

**Установка:** скачайте `Kinopolka-….apk` из последнего выпуска. Нужен Android 8 или новее и процессор ARM.

**Сборка:** `gradlew assembleDebug`. Подписанная сборка требует своего ключа, в репозитории его нет.

**Лицензия:** GPL-3.0, см. [LICENSE](LICENSE). Воспроизведение: [AndroidX Media3](https://github.com/androidx/media) (Apache 2.0) и модуль FFmpeg из [jellyfin-androidx-media](https://github.com/jellyfin/jellyfin-androidx-media) (GPL-3.0).

This product uses the TMDB API but is not endorsed or certified by TMDB.
