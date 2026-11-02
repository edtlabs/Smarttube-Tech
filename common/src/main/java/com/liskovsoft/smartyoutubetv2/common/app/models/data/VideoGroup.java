package com.liskovsoft.smartyoutubetv2.common.app.models.data;

import com.liskovsoft.mediaserviceinterfaces.data.ChapterItem;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.sharedutils.prefs.GlobalPreferences;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService.State;
import com.liskovsoft.smartyoutubetv2.common.prefs.BlockedChannelData;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class VideoGroup {
    /**
     * Add at the end of the existing group
     */
    public static final int ACTION_APPEND = 0;
    /**
     * Clear whole fragment and then add this group
     */
    public static final int ACTION_REPLACE = 1;
    public static final int ACTION_REMOVE = 2;
    public static final int ACTION_REMOVE_AUTHOR = 3;
    public static final int ACTION_SYNC = 4;
    /**
     * Add at the begin of the existing group
     */
    public static final int ACTION_PREPEND = 5;
    /** YouTube says "1 month ago" from day 30 up to day 59, so only "4 weeks ago" and newer count as recent. */
    static final long MAX_RECENT_AGE_MS = 2592000000L; // 30 days
    private static final long MAX_SONG_DURATION_MS = 720000L; // 12 min: longer is a mix
    private static final int ROW_VISIBLE_LIMIT = 12;
    private static final int MAX_SHOWN_IDS = 3000;
    private static final Pattern ABSOLUTE_DATE_PATTERN = Pattern.compile("([A-Za-z]{3,9})\\.?\\s+(\\d{1,2})(?:,?\\s+(\\d{4}))?\\b");
    private static final Pattern RELATIVE_DATE_PATTERN = Pattern.compile("(\\d{1,6})\\s+(second|minute|hour|day|week|month|year)s?\\s+ago", Pattern.CASE_INSENSITIVE);
    private static final Pattern PORK_TITLE_PATTERN = Pattern.compile("pork|bacon|\\bham\\b|\\blard\\b|prosciutto|pancetta|chorizo|carnitas|char siu|spare ribs?", Pattern.CASE_INSENSITIVE);
    private static final Pattern SPORTS_PATTERN = Pattern.compile("\\b(sports?|sporting|NFL|NBA|MLB|NHL|UFC|WWE|FIFA|UEFA|NASCAR|Formula\\s*1|Premier League|La Liga|Serie A|Bundesliga|Olympics?|ESPN|Sky Sports|DAZN|TSN|SportsCenter|world cup|super bowl|playoffs?|cricket|tennis|golf|boxing|MMA)\\b", Pattern.CASE_INSENSITIVE);
    /** The owner's SmartTube genres: rap, R&B (incl. slow R&B), hip-hop, trap and neo-soul. */
    private static final Pattern MUSIC_GENRE_PATTERN = Pattern.compile("\\b(rap|r&b|r'n'b|rnb|rhythm and blues|hip[\\s-]?hop|trap|neo[\\s-]?soul|slow jams?)\\b", Pattern.CASE_INSENSITIVE);
    /** Songs only: no films, shows, talk or beat uploads on the Music shelf. */
    private static final Pattern NOT_A_SONG_PATTERN = Pattern.compile("\\b(full movie|movie|movies|film|trailer|episode|season \\d+|interview|podcast|reaction|reacts?|review|documentary|behind the scenes|vlog|livestream|live stream|news|breakdown|explained|tutorial|how to|type beat|instrumental|karaoke|8d audio|sped up|slowed|nightcore|loop|cover)\\b", Pattern.CASE_INSENSITIVE);
    /** Anything advertising a property transaction. */
    private static final Pattern PROPERTY_PATTERN = Pattern.compile("\\b(for sale|for rent|for lease|to rent|rental|realtor|real estate|realty|mls|acreage|open house|auction|foreclosure|listing|land for|property for|cheap land|off[\\s-]grid property|house tour|home tour|buy before|priced out|land investing|invest in real estate|homes? for sale|houses? for sale|towns? about to blow)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern MICHIGAN_PATTERN = Pattern.compile("\\bmichigan\\b", Pattern.CASE_INSENSITIVE);
    /** Dictionary-style explainers instead of projects. */
    private static final Pattern DEFINITION_PATTERN = Pattern.compile("\\b(what is|what are|what's|explained|explainer|definition|define|meaning of|dictionary|terminology|introduction to|intro to|crash course)\\b|\\b101\\b", Pattern.CASE_INSENSITIVE);
    /** Long-form mixes and playlists, not songs. */
    private static final Pattern MUSIC_MIX_PATTERN = Pattern.compile("\\b(mix|mixtape|megamix|playlist|compilation|nonstop|non-stop|full album|album|dj set|hour|hours|best of)\\b", Pattern.CASE_INSENSITIVE);
    /** Video ids from the server watch history (complements the local playback history). */
    private static volatile Set<String> sHistoryIds = java.util.Collections.emptySet();
    /** Title of the Other row built from the user's recommendations. */
    public static final String SIMILAR_ROW_TITLE = "Similar to what you watch";
    /** Ids offered by the section's current load: rows of one section never repeat a video. */
    private static final Map<Integer, Set<String>> sSectionVideoIds = new HashMap<>();
    /** Ids shown by earlier loads of the section: a refresh puts unseen videos first. */
    private static final Map<Integer, Set<String>> sShownIds = new HashMap<>();
    private static final String TAG = VideoGroup.class.getSimpleName();
    private int mId;
    private String mTitle;
    private List<Video> mVideos;
    private MediaGroup mMediaGroup;
    private BrowseSection mSection;
    private int mPosition = -1;
    private int mAction = ACTION_APPEND;
    private int mType = -1;
    public boolean isQueue;

    public static VideoGroup from(BrowseSection section) {
        return from((MediaGroup) null, section);
    }

    public static VideoGroup from(MediaGroup mediaGroup) {
        return from(mediaGroup, (BrowseSection) null);
    }

    public static VideoGroup from(BrowseSection section, int groupPosition) {
        return from((MediaGroup) null, section, groupPosition);
    }

    public static VideoGroup from(MediaGroup mediaGroup, BrowseSection section) {
        return from(mediaGroup, section, -1);
    }

    public static VideoGroup from(Video item) {
        return from(item, extractGroupPosition(item));
    }

    public static VideoGroup from(Video item, int groupPosition) {
        return from(new ArrayList<>(Collections.singletonList(item)), null, groupPosition);
    }

    public static VideoGroup from(List<Video> items) {
        return from(items, null);
    }

    public static VideoGroup from(List<Video> items, BrowseSection section) {
        return from(items, section, extractGroupPosition(items));
    }

    public static VideoGroup from(List<Video> items, BrowseSection section, int groupPosition) {
        VideoGroup videoGroup = new VideoGroup();
        // Getting topmost element. Could help when syncing multi rows fragments.
        Video topItem = findTopmostItemWithGroup(items);
        if (topItem != null && topItem.getGroup() != null) {
            videoGroup.mId = topItem.getGroup().getId();
            videoGroup.mTitle = topItem.getGroup().getTitle();
        }
        videoGroup.mVideos = items;
        videoGroup.mPosition = groupPosition;
        videoGroup.mSection = section;

        for (Video item : items) {
            // Section as playlist fix. Don't change the root.
            if (item.getGroup() == null || section != null) {
                item.setGroup(videoGroup);
            }
        }

        return videoGroup;
    }

    public static VideoGroup from(MediaGroup mediaGroup, BrowseSection section, int groupPosition) {
        VideoGroup videoGroup = new VideoGroup();
        videoGroup.mSection = section;
        videoGroup.mPosition = groupPosition;
        videoGroup.mVideos = new ArrayList<>();
        videoGroup.mMediaGroup = mediaGroup;
        videoGroup.mTitle = mediaGroup != null && mediaGroup.getTitle() != null ?
                mediaGroup.getTitle() : section != null ? section.getTitle() : null;
        // Fix duplicated rows e.g. Shorts
        //videoGroup.mId = !TextUtils.isEmpty(videoGroup.mTitle) ? videoGroup.mTitle.hashCode() : videoGroup.hashCode();
        videoGroup.mId = videoGroup.hashCode();

        if (mediaGroup == null) {
            return videoGroup;
        }

        if (mediaGroup.getMediaItems() == null) {
            Log.e(TAG, "MediaGroup doesn't contain media items. Title: " + mediaGroup.getTitle());
            return videoGroup;
        }

        addItems(videoGroup, mediaGroup.getMediaItems());

        return videoGroup;
    }

    public static VideoGroup from(VideoGroup baseGroup, MediaGroup mediaGroup) {
        baseGroup.mMediaGroup = mediaGroup;

        if (mediaGroup == null) {
            return baseGroup;
        }

        if (mediaGroup.getMediaItems() == null) {
            Log.e(TAG, "MediaGroup doesn't contain media items. Title: " + mediaGroup.getTitle());
            return baseGroup;
        }

        addItems(baseGroup, mediaGroup.getMediaItems());

        baseGroup.mAction = ACTION_APPEND;

        return baseGroup;
    }

    public static VideoGroup from(VideoGroup baseGroup, VideoGroup newGroup) {
        baseGroup.mMediaGroup = newGroup.mMediaGroup;

        if (newGroup.mMediaGroup == null) {
            return baseGroup;
        }

        if (newGroup.getVideos() == null) {
            Log.e(TAG, "MediaGroup doesn't contain media items. Title: " + newGroup.getTitle());
            return baseGroup;
        }

        for (Video video : newGroup.getVideos()) {
            baseGroup.add(video);
        }

        baseGroup.mAction = ACTION_APPEND;

        return baseGroup;
    }

    public static VideoGroup fromChapters(List<ChapterItem> chapters, String title) {
        VideoGroup videoGroup = new VideoGroup();
        videoGroup.mTitle = title;
        videoGroup.mVideos = new ArrayList<>();

        for (ChapterItem chapter : chapters) {
            Video video = Video.from(chapter);

            videoGroup.add(video);
        }

        return videoGroup;
    }

    public List<Video> getVideos() {
        // NOTE: Don't make the collection read only
        // The collection will be filtered inside VideoGroupObjectAdapter
        return Collections.unmodifiableList(mVideos);
    }

    public String getTitle() {
        return mTitle;
    }

    /**
     * The title is converted to unique row id.
     */
    public void setTitle(String title) {
        mTitle = title;

        //if (!TextUtils.isEmpty(title) && (mId == 0 || mId == hashCode())) {
        //    mId = title.hashCode();
        //}
    }

    public int getId() {
        return mId;
    }

    public void setId(int id) {
        mId = id;
    }

    public MediaGroup getMediaGroup() {
        return mMediaGroup;
    }

    public BrowseSection getSection() {
        return mSection;
    }

    public boolean isShorts() {
        if (isEmpty()) {
            return false;
        }

        for (int i = 0; i < Math.min(8, mVideos.size()); i++) {
             if (!mVideos.get(i).isShorts)
                 return false;
        }

        return true;
    }

    public boolean isChapters() {
        return !isEmpty() && mVideos.get(0).isChapter;
    }

    /**
     * Group position in multi-grid fragments<br/>
     * It isn't used on other types of fragments.
     */
    public int getPosition() {
        return mPosition;
    }

    public void setPosition(int position) {
        mPosition = position;
    }

    public int getAction() {
        return mAction;
    }

    public void setAction(int action) {
        mAction = action;

        if (action == ACTION_PREPEND) {
            mPosition = 0;
        }
    }

    public int getType() {
        return mType != -1 ? mType : getMediaGroup() != null ? getMediaGroup().getType() : mSection != null ? mSection.getId() : -1;
    }

    public void setType(int type) {
        mType = type;
    }

    public String getReloadPageKey() {
        return getMediaGroup() != null ? getMediaGroup().getReloadPageKey() : null;
    }

    public String getNextPageKey() {
        return getMediaGroup() != null ? getMediaGroup().getNextPageKey() : null;
    }

    /**
     * Lightweight copy (without nested videos)
     */
    public VideoGroup copy() {
        VideoGroup videoGroup = new VideoGroup();
        videoGroup.mId = mId;
        videoGroup.mTitle = mTitle;
        videoGroup.mPosition = mPosition;

        return videoGroup;
    }

    /**
     * Getting topmost element. Could help when syncing multi rows fragments.
     */
    private static Video findTopmostItemWithGroup(List<Video> items) {
        if (items.isEmpty()) {
            return null;
        }

        for (int i = (items.size() - 1); i >= 0; i--) {
            Video video = items.get(i);
            if (video.getGroup() != null) {
                return video;
            }
        }

        return items.get(items.size() - 1); // No group. Fallback to last item then.
    }

    private static int extractGroupPosition(List<Video> items) {
        if (items == null || items.isEmpty()) {
            return -1;
        }

        return extractGroupPosition(findTopmostItemWithGroup(items));
    }

    private static int extractGroupPosition(Video item) {
        int groupPosition = -1;

        if (item != null) {
            groupPosition = item.groupPosition;
        }

        return groupPosition;
    }

    public void removeAllBefore(Video video) {
        if (mVideos == null) {
            return;
        }

        removeAllBefore(mVideos.indexOf(video));
    }

    public void removeAllBefore(int index) {
        if (mVideos == null) {
            return;
        }

        if (index <= 0 || index >= mVideos.size()) {
            return;
        }

        mVideos = mVideos.subList(index, mVideos.size());
    }

    /**
     * Remove playlist id from all videos
     */
    public void stripPlaylistInfo() {
        if (mVideos == null) {
            return;
        }

        for (Video video : mVideos) {
            video.playlistId = null;
            video.remotePlaylistId = null;
        }
    }

    public Video findVideoById(String videoId) {
        if (mVideos == null) {
            return null;
        }

        Video result = null;

        for (Video video : mVideos) {
            if (Helpers.equals(videoId, video.videoId)) {
                result = video;
                break;
            }
        }

        return result;
    }

    public void clear() {
        if (mVideos == null) {
            return;
        }

        mVideos.clear();
    }

    public boolean contains(Video video) {
        if (mVideos == null) {
            return false;
        }

        return mVideos.contains(video);
    }

    public int getSize() {
        if (mVideos == null) {
            return -1;
        }

        return mVideos.size();
    }

    public int indexOf(Video video) {
        if (mVideos == null) {
            return -1;
        }

        return mVideos.indexOf(video);
    }

    public Video get(int idx) {
        if (mVideos == null) {
            return null;
        }

        return mVideos.get(idx);
    }

    public void remove(Video video) {
        if (mVideos == null) {
            return;
        }

        try {
            // ConcurrentModificationException fix?
            mVideos.remove(video);
        } catch (UnsupportedOperationException | ConcurrentModificationException e) { // read only collection
            e.printStackTrace();
        }
    }

    public boolean isEmpty() {
        try {
            return mVideos == null || mVideos.isEmpty();
        } catch (ConcurrentModificationException e) {
            e.printStackTrace();
        }

        return true;
    }

    public void add(Video video) {
        // TODO: remove the hack someday.
        // Dirty hack for avoiding group duplication.
        // Duplicated items suddenly appeared in Home, Subscriptions and History.
        // See: VideoGroupObjectAdapter.mVideoItems
        if (mVideos != null && mVideos.contains(video)) {
            return;
        }

        int size = getSize();
        add(size != -1 ? size : 0, video);
    }

    public void add(int idx, Video video) {
        if (video == null || video.isEmpty() || isChannelBlocked(video) || isWatchedSuggestion(video) || isSports(video)) {
            return;
        }

        if (mVideos == null) {
            mVideos = new ArrayList<>();
        }

        // Group position in multi-grid fragments
        video.groupPosition = mPosition;
        video.setGroup(this);

        VideoStateService stateService = VideoStateService.instance(null);
        if (stateService != null && (video.percentWatched == -1 || video.percentWatched == 100)) {
            State state = stateService.getByVideoId(video.videoId);
            video.sync(state);
        }

        mVideos.add(idx, video);
    }

    /**
     * Called before a section (re)loads. What the previous load offered becomes "shown",
     * so the new load leads with videos the user hasn't been offered yet.
     */
    public static void startSectionLoad(int sectionId) {
        Integer key = Integer.valueOf(sectionId);
        Set<String> offered = sSectionVideoIds.remove(key);
        if (offered == null || offered.isEmpty()) {
            return;
        }
        Set<String> shown = sShownIds.get(key);
        if (shown == null || shown.size() > MAX_SHOWN_IDS) {
            shown = new HashSet<>();
            sShownIds.put(key, shown);
        }
        shown.addAll(offered);
    }

    private static void addItems(VideoGroup videoGroup, List<MediaItem> items) {
        List<Video> videos = new ArrayList<>();
        for (MediaItem item : items) {
            videos.add(Video.from(item));
        }
        BrowseSection browseSection = videoGroup.mSection;
        int sectionId = browseSection != null ? browseSection.getId() : -1;
        if (browseSection == null) {
            for (Video video : videos) {
                videoGroup.add(video);
            }
            return;
        }
        // Grid sections (Home, News) get the same cuts, just without the 12-item row cap.
        if (browseSection.getType() != BrowseSection.TYPE_ROW) {
            addGridItems(videoGroup, videos, sectionId);
            return;
        }
        boolean isMusic = isMusicSection(sectionId);
        // Playlists, pinned channels and other untouched rows keep their own order and content.
        if (!isFilteredSection(sectionId) && !isMusic) {
            for (Video video : videos) {
                videoGroup.add(video);
            }
            return;
        }
        boolean isPersonalRow = PersonalFeed.ROW_TITLE.equals(videoGroup.getTitle());
        Map<String, Integer> authorCounts = new HashMap<>();
        int watched = 0, outdated = 0, offered = 0, notSong = 0;
        sortFreshFirst(videos, sectionId);
        for (Video video : videos) {
            if (video == null || video.isEmpty() || videoGroup.getSize() >= rowLimit(sectionId)) {
                continue;
            }

            boolean keep = !videoGroup.isChannelBlocked(video)
                    && !isPorkTitle(video)
                    && !isSports(video)
                    && !isWatched(video)
                    && !isPropertyListing(video)
                    && !isMichigan(video)
                    && !isDefinitionTalk(video, sectionId)
                    && !isAuthorOverused(video, authorCounts, sectionId, isPersonalRow)
                    && !isOutdated(video, sectionId)
                    && !isAlreadyOffered(video, sectionId)
                    && !isShownInCategory(video, sectionId);

            if (keep && isMusic) {
                // Search rows name the genre in their title; own videos must name it themselves.
                keep = isSong(video) && isMusicGenre(video, videoGroup);
                notSong += keep ? 0 : 1;
            }

            if (!keep) {
                watched += isWatched(video) ? 1 : 0;
                outdated += isOutdated(video, sectionId) ? 1 : 0;
                offered += isAlreadyOffered(video, sectionId) ? 1 : 0;
                continue;
            }

            videoGroup.add(video);
            markOffered(sectionId, video);
            countAuthor(video, authorCounts, sectionId);
        }

        Log.d(TAG, "Row '%s' (section %s): %s in, %s kept; dropped watched=%s old/undated=%s repeat=%s notSong=%s",
                videoGroup.getTitle(), sectionId, videos.size(), videoGroup.getSize(), watched, outdated, offered, notSong);
    }

    private static void addGridItems(VideoGroup videoGroup, List<Video> videos, int sectionId) {
        if (!isFilteredSection(sectionId)) {
            for (Video video : videos) {
                videoGroup.add(video);
            }
            return;
        }

        sortFreshFirst(videos, sectionId);
        for (Video video : videos) {
            if (video == null || video.isEmpty()) {
                continue;
            }
            boolean keep = !videoGroup.isChannelBlocked(video)
                    && !isPorkTitle(video)
                    && !isSports(video)
                    && !isWatched(video)
                    && !isPropertyListing(video)
                    && !isMichigan(video)
                    && !isDefinitionTalk(video, sectionId)
                    && !isOutdated(video, sectionId)
                    && !isAlreadyOffered(video, sectionId);
            if (keep) {
                videoGroup.add(video);
                markOffered(sectionId, video);
            }
        }
    }

    /** Sections whose shelves are curated here; History, playlists and channels must stay untouched. */
    private static boolean isFilteredSection(int id) {
        return id == MediaGroup.TYPE_HOME || id == MediaGroup.TYPE_NEWS || id == TechSection.TYPE_OTHER
                || id == TechSection.TYPE_TECHNOLOGY || id == TechSection.TYPE_SUSTAINABILITY || id == TechSection.TYPE_FOOD;
    }

    static boolean isAlreadyOffered(Video video, int sectionId) {
        if (video == null || video.videoId == null) {
            return false;
        }
        Set<String> ids = sSectionVideoIds.get(Integer.valueOf(sectionId));
        return ids != null && ids.contains(video.videoId);
    }

    static void markOffered(int sectionId, Video video) {
        if (video == null || video.videoId == null) {
            return;
        }
        Set<String> ids = sSectionVideoIds.get(Integer.valueOf(sectionId));
        if (ids == null) {
            ids = new HashSet<>();
            sSectionVideoIds.put(Integer.valueOf(sectionId), ids);
        }
        ids.add(video.videoId);
    }

    private static boolean isPorkTitle(Video video) {
        return video.title != null && PORK_TITLE_PATTERN.matcher(video.title).find();
    }

    /** Other has only two rows (own videos, recommendations), so they may run longer. */
    private static int rowLimit(int sectionId) {
        return sectionId == TechSection.TYPE_OTHER ? 3 * ROW_VISIBLE_LIMIT : ROW_VISIBLE_LIMIT;
    }

    /** Newest first, but videos an earlier load of this section already offered go last. */
    private static void sortFreshFirst(List<Video> videos, int sectionId) {
        Set<String> shown = sShownIds.get(Integer.valueOf(sectionId));
        Collections.sort(videos, (first, second) -> {
            int byShown = Boolean.compare(isIn(shown, first), isIn(shown, second));
            return byShown != 0 ? byShown : Long.compare(ageOrMax(first), ageOrMax(second));
        });
    }

    private static boolean isIn(Set<String> ids, Video video) {
        return ids != null && video != null && video.videoId != null && ids.contains(video.videoId);
    }

    /** Other must not repeat what the categories already offer. */
    private static boolean isShownInCategory(Video video, int sectionId) {
        if (sectionId != TechSection.TYPE_OTHER) {
            return false;
        }
        for (int category : new int[] {TechSection.TYPE_TECHNOLOGY, TechSection.TYPE_SUSTAINABILITY, TechSection.TYPE_FOOD, MediaGroup.TYPE_MUSIC}) {
            Integer key = Integer.valueOf(category);
            if (isIn(sSectionVideoIds.get(key), video) || isIn(sShownIds.get(key), video)) {
                return true;
            }
        }
        return false;
    }

    private static long ageOrMax(Video video) {
        long ageMs = video.mediaItem != null ? parseAgeMs(dateTextOf(video.mediaItem)) : -1L;
        return ageMs != -1 ? ageMs : Long.MAX_VALUE;
    }

    /**
     * The upload date as YouTube shows it. TV tiles often leave the published field empty
     * and put the date in the info line instead ("Channel \u2022 12K views \u2022 3 days ago").
     */
    static String dateTextOf(MediaItem item) {
        if (item == null) {
            return null;
        }
        String published = item.getProductionDate();
        if (published != null && !published.trim().isEmpty()) {
            return published;
        }
        CharSequence info = item.getSecondTitle();
        return info != null ? info.toString() : null;
    }

    static boolean isOutdated(Video video, int sectionId) {
        if (video == null || video.mediaItem == null || !isNewestFirstSection(sectionId)) {
            return false;
        }
        long ageMs = parseAgeMs(dateTextOf(video.mediaItem));
        if (ageMs != -1) {
            return ageMs >= MAX_RECENT_AGE_MS;
        }
        // No readable date. Categories only take what is provably new: an undated tile or a live stream can be years old.
        // Elsewhere keep the old rule: an empty or live date passes, an unreadable one doesn't.
        String published = video.mediaItem.getProductionDate();
        boolean hasPublished = published != null && !published.trim().isEmpty()
                && !published.toLowerCase(Locale.ROOT).contains("watching");
        return isStrictSection(sectionId) || hasPublished;
    }

    private static boolean isStrictSection(int id) {
        return isTopicSection(id) || isMusicSection(id) || id == TechSection.TYPE_OTHER;
    }

    private static boolean isMusicSection(int sectionId) {
        return sectionId == MediaGroup.TYPE_MUSIC;
    }

    private static boolean isNewestFirstSection(int id) {
        return id == MediaGroup.TYPE_HOME || id == MediaGroup.TYPE_TRENDING || id == MediaGroup.TYPE_MUSIC
                || id == MediaGroup.TYPE_NEWS || id == MediaGroup.TYPE_GAMING || id == MediaGroup.TYPE_SPORTS
                || id == MediaGroup.TYPE_LIVE || id == MediaGroup.TYPE_KIDS_HOME || id == MediaGroup.TYPE_SUGGESTIONS
                || id == MediaGroup.TYPE_RECOMMENDED || id == MediaGroup.TYPE_MOVIES
                || id == TechSection.TYPE_TECHNOLOGY || id == TechSection.TYPE_SUSTAINABILITY
                || id == TechSection.TYPE_FOOD || id == TechSection.TYPE_SUBS || id == TechSection.TYPE_OTHER;
    }

    static long parseAgeMs(String text) {
        if (text == null) {
            return -1L;
        }
        Matcher matcher = RELATIVE_DATE_PATTERN.matcher(text);
        if (!matcher.find()) {
            return parseAbsoluteAgeMs(text);
        }
        long count = Long.parseLong(matcher.group(1));
        long unitMs;
        switch (matcher.group(2).toLowerCase(Locale.ROOT)) {
            case "second": unitMs = 1000L; break;
            case "minute": unitMs = 60000L; break;
            case "hour": unitMs = 3600000L; break;
            case "day": unitMs = 86400000L; break;
            case "week": unitMs = 604800000L; break;
            case "month": unitMs = 2592000000L; break;
            case "year": unitMs = 31536000000L; break;
            default: return -1L;
        }
        return count * unitMs;
    }

    private static long parseAbsoluteAgeMs(String text) {
        Matcher matcher = ABSOLUTE_DATE_PATTERN.matcher(text);
        if (!matcher.find()) {
            return -1L;
        }
        int month = monthIndex(matcher.group(1));
        if (month == -1) {
            return -1L;
        }
        Calendar now = Calendar.getInstance();
        int year = matcher.group(3) == null ? now.get(Calendar.YEAR) : Integer.parseInt(matcher.group(3));
        Calendar date = Calendar.getInstance();
        date.clear();
        date.set(year, month, Integer.parseInt(matcher.group(2)));
        if (matcher.group(3) == null && date.after(now)) {
            date.set(Calendar.YEAR, year - 1);
        }
        return Math.max(System.currentTimeMillis() - date.getTimeInMillis(), 0L);
    }

    private static int monthIndex(String name) {
        String[] months = {"jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"};
        String prefix = name.toLowerCase(Locale.ROOT);
        if (prefix.length() > 3) {
            prefix = prefix.substring(0, 3);
        }
        for (int i = 0; i < months.length; i++) {
            if (months[i].equals(prefix)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isPropertyListing(Video video) {
        return video.title != null && PROPERTY_PATTERN.matcher(video.title).find();
    }

    private static boolean isMichigan(Video video) {
        return video.title != null && MICHIGAN_PATTERN.matcher(video.title).find();
    }

    /** Only topic shelves reject dictionary-style videos; elsewhere the phrase can be legitimate. */
    private static boolean isDefinitionTalk(Video video, int sectionId) {
        return isTopicSection(sectionId) && video.title != null && DEFINITION_PATTERN.matcher(video.title).find();
    }

    private static boolean isMusicMix(Video video) {
        String title = video.title;
        String author = video.getAuthor();
        return (title != null && MUSIC_MIX_PATTERN.matcher(title).find())
                || (author != null && MUSIC_MIX_PATTERN.matcher(author).find());
    }

    private static boolean isTopicSection(int id) {
        return id == TechSection.TYPE_TECHNOLOGY || id == TechSection.TYPE_SUSTAINABILITY || id == TechSection.TYPE_FOOD;
    }

    private static int maxPerAuthor(int sectionId) {
        if (isTopicSection(sectionId) || isMusicSection(sectionId)) {
            return 1;
        }
        if (sectionId == MediaGroup.TYPE_HOME || sectionId == MediaGroup.TYPE_NEWS || sectionId == TechSection.TYPE_OTHER) {
            return 2;
        }
        return 0;
    }

    private static String normalizeAuthor(Video video) {
        String author = video.getAuthor();
        return author == null || author.trim().isEmpty() ? null : author.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean isAuthorOverused(Video video, Map<String, Integer> counts, int sectionId, boolean isPersonalRow) {
        // The user's own channels may show up to three new uploads each.
        int max = isPersonalRow ? 3 : maxPerAuthor(sectionId);
        String author = normalizeAuthor(video);
        return max > 0 && author != null && counts.getOrDefault(author, 0) >= max;
    }

    private static void countAuthor(Video video, Map<String, Integer> counts, int sectionId) {
        if (maxPerAuthor(sectionId) <= 0) {
            return;
        }
        String author = normalizeAuthor(video);
        if (author != null) {
            counts.merge(author, 1, Integer::sum);
        }
    }

    private boolean isChannelBlocked(Video video) {
        if (video.isChapter) {
            return false;
        }

        BlockedChannelData blockedChannelData = BlockedChannelData.instance(GlobalPreferences.context());

        if (blockedChannelData.isEmpty()) {
            return false;
        }

        // Filter out videos from blacklisted channels
        String channelId = video.channelId;
        String channelName = video.getAuthor();

        return blockedChannelData.containsChannel(channelId, channelName);
    }

    private boolean isWatchedSuggestion(Video video) {
        return isNewestFirstSection(getType()) && isWatched(video);
    }

    /**
     * Drops anything already in the local playback history, not just the first Home row.
     */
    private static boolean isWatched(Video video) {
        if (video == null) {
            return false;
        }

        if (video.percentWatched > 95 || video.percentWatched == Video.MIN_WATCHED_PERCENT) {
            return true;
        }

        if (video.videoId == null) {
            return false;
        }

        if (sHistoryIds.contains(video.videoId)) {
            return true;
        }

        VideoStateService stateService = VideoStateService.instance(null);
        if (stateService == null) {
            return false;
        }

        // Anything already in the local playback history counts as seen.
        State state = stateService.getByVideoId(video.videoId);
        return state != null && (state.positionMs > 0 || state.durationMs > 0);
    }

    private static boolean isSports(Video video) {
        if (video == null) {
            return false;
        }
        String title = video.title;
        String author = video.getAuthor();
        return (title != null && SPORTS_PATTERN.matcher(title).find())
                || (author != null && SPORTS_PATTERN.matcher(author).find());
    }
    /**
     * A single new song: no live radio, playlist/album tiles, mixes, films or talk.
     */
    private static boolean isSong(Video video) {
        if (video.isLive || (video.getDurationMs() <= 0 && video.playlistId != null)) {
            return false;
        }
        if (video.getDurationMs() > MAX_SONG_DURATION_MS || isMusicMix(video)) {
            return false;
        }
        String title = video.title != null ? video.title : "";
        return !NOT_A_SONG_PATTERN.matcher(title).find();
    }


    /** Rap, R&B, slow R&B, hip-hop, trap and neo-soul only. */
    private static boolean isMusicGenre(Video video, VideoGroup group) {
        String row = group.getTitle();
        if (row != null && MUSIC_GENRE_PATTERN.matcher(row).find()) {
            return true;
        }
        String title = video.title;
        String author = video.getAuthor();
        return (title != null && MUSIC_GENRE_PATTERN.matcher(title).find())
                || (author != null && MUSIC_GENRE_PATTERN.matcher(author).find());
    }

    /** Server watch history, so videos watched on other devices count as seen. */
    public static void setHistoryIds(Set<String> videoIds) {
        sHistoryIds = videoIds == null ? java.util.Collections.<String>emptySet() : new HashSet<>(videoIds);
    }

}
