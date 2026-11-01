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
    private static final long MAX_SUGGESTION_AGE_MS = 604800000L; // 7 days
    private static final long MAX_MUSIC_AGE_MS = 2678400000L; // 31 days
    private static final int ROW_VISIBLE_LIMIT = 8;
    private static final Pattern ABSOLUTE_DATE_PATTERN = Pattern.compile("([A-Za-z]{3,9})\\.?\\s+(\\d{1,2})(?:,?\\s+(\\d{4}))?\\b");
    private static final Pattern RELATIVE_DATE_PATTERN = Pattern.compile("(\\d{1,6})\\s+(second|minute|hour|day|week|month|year)s?\\s+ago", Pattern.CASE_INSENSITIVE);
    private static final Pattern PORK_TITLE_PATTERN = Pattern.compile("pork|bacon|\\bham\\b|\\blard\\b|prosciutto|pancetta|chorizo|carnitas|char siu|spare ribs?", Pattern.CASE_INSENSITIVE);
    private static final Pattern SPORTS_PATTERN = Pattern.compile("\\b(sports?|sporting|NFL|NBA|MLB|NHL|UFC|WWE|FIFA|UEFA|NASCAR|Formula\\s*1|Premier League|La Liga|Serie A|Bundesliga|Olympics?|ESPN|Sky Sports|DAZN|TSN|SportsCenter|world cup|super bowl|playoffs?|cricket|tennis|golf|boxing|MMA)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern MUSIC_GENRE_PATTERN = Pattern.compile("\\b(rap|r&b|r'n'b|rnb|rhythm and blues|hip[\\s-]?hop|trap|neo[\\s-]?soul|slow jams?)\\b", Pattern.CASE_INSENSITIVE);
    private static volatile Set<String> sSubscribedChannelIds = java.util.Collections.emptySet();
    private static final Set<String> sSeenIds = new HashSet<>();
    private static final Map<Integer, Set<String>> sSectionChannelIds = new HashMap<>();
    private static final Map<Integer, List<Video>> sOverflow = new HashMap<>();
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

    public static void clearOverflow(int sectionId) {
        sSectionChannelIds.remove(Integer.valueOf(sectionId));
        sOverflow.remove(Integer.valueOf(sectionId));
    }

    public static List<Video> getOverflowVideos() {
        List<Video> result = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (List<Video> videos : sOverflow.values()) {
            for (Video video : videos) {
                if (video.videoId == null || ids.add(video.videoId)) {
                    result.add(video);
                }
            }
        }
        sortNewestFirst(result);
        return result;
    }

    private static void addItems(VideoGroup videoGroup, List<MediaItem> items) {
        List<Video> videos = new ArrayList<>();
        for (MediaItem item : items) {
            videos.add(Video.from(item));
        }
        BrowseSection browseSection = videoGroup.mSection;
        int sectionId = browseSection != null ? browseSection.getId() : -1;
        if (!isNewestFirstSection(sectionId)) {
            for (Video video : videos) {
                videoGroup.add(video);
            }
            return;
        }
        boolean isRow = browseSection.getType() == BrowseSection.TYPE_ROW;
        boolean isMusic = isMusicSection(sectionId);
        sortNewestFirst(videos);
        for (Video video : videos) {
            if (video != null && !video.isEmpty() && !videoGroup.isChannelBlocked(video) && !isPorkTitle(video) && !isSports(video)
                    && !isWatched(video, sectionId)
                    && (!isMusic || (isMusicTrack(video) && isMusicGenre(video, videoGroup)))
                    && (isSubscribed(video) || (!isOutdated(video, sectionId) && !isAlreadyOffered(video, sectionId)))) {
                if (isRow && videoGroup.getSize() >= ROW_VISIBLE_LIMIT) {
                    addOverflow(sectionId, video);
                } else {
                    videoGroup.add(video);
                }
                markOffered(sectionId, video);
            }
        }
    }

    private static void addOverflow(int sectionId, Video video) {
        List<Video> videos = sOverflow.get(Integer.valueOf(sectionId));
        if (videos == null) {
            videos = new ArrayList<>();
            sOverflow.put(Integer.valueOf(sectionId), videos);
        }
        if (!videos.contains(video)) {
            videos.add(video);
        }
    }

    static boolean isAlreadyOffered(Video video, int sectionId) {
        if (video.videoId != null && sSeenIds.contains(video.videoId)) {
            return true;
        }
        if (video.channelId == null) {
            return false;
        }
        Set<String> channelIds = sSectionChannelIds.get(Integer.valueOf(sectionId));
        return channelIds != null && channelIds.contains(video.channelId);
    }

    static void markOffered(int sectionId, Video video) {
        if (video.videoId != null) {
            sSeenIds.add(video.videoId);
        }
        if (video.channelId != null) {
            Set<String> channelIds = sSectionChannelIds.get(Integer.valueOf(sectionId));
            if (channelIds == null) {
                channelIds = new HashSet<>();
                sSectionChannelIds.put(Integer.valueOf(sectionId), channelIds);
            }
            channelIds.add(video.channelId);
        }
    }

    private static boolean isPorkTitle(Video video) {
        return video.title != null && PORK_TITLE_PATTERN.matcher(video.title).find();
    }

    private static void sortNewestFirst(List<Video> videos) {
        Collections.sort(videos, (first, second) -> Long.compare(ageOrMax(first), ageOrMax(second)));
    }

    private static long ageOrMax(Video video) {
        long ageMs = video.mediaItem != null ? parseAgeMs(video.mediaItem.getProductionDate()) : -1L;
        return ageMs != -1 ? ageMs : Long.MAX_VALUE;
    }

    static boolean isOutdated(Video video, int sectionId) {
        if (video == null || video.mediaItem == null || !isNewestFirstSection(sectionId)) {
            return false;
        }
        String date = video.mediaItem.getProductionDate();
        if (date == null || date.trim().isEmpty() || date.toLowerCase(Locale.ROOT).contains("watching")) {
            return false;
        }
        long ageMs = parseAgeMs(date);
        return ageMs == -1 || ageMs > maxAgeMs(sectionId);
    }

    private static boolean isMusicSection(int sectionId) {
        return sectionId == MediaGroup.TYPE_MUSIC;
    }

    private static long maxAgeMs(int sectionId) {
        return isMusicSection(sectionId) ? MAX_MUSIC_AGE_MS : MAX_SUGGESTION_AGE_MS;
    }

    private static boolean isNewestFirstSection(int id) {
        return id == MediaGroup.TYPE_HOME || id == MediaGroup.TYPE_TRENDING || id == MediaGroup.TYPE_MUSIC
                || id == MediaGroup.TYPE_NEWS || id == MediaGroup.TYPE_GAMING || id == MediaGroup.TYPE_SPORTS
                || id == MediaGroup.TYPE_LIVE || id == MediaGroup.TYPE_KIDS_HOME || id == MediaGroup.TYPE_SUGGESTIONS
                || id == MediaGroup.TYPE_RECOMMENDED || id == MediaGroup.TYPE_MOVIES
                || id == 23 || id == 24 || id == 25 || id == 26;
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
        return isWatched(video, getType());
    }

    /**
     * Drops anything already in the local playback history, not just the first Home row.
     */
    private static boolean isWatched(Video video, int sectionId) {
        if (video == null || !isNewestFirstSection(sectionId)) {
            return false;
        }

        if (video.percentWatched > 95 || video.percentWatched == Video.MIN_WATCHED_PERCENT) {
            return true;
        }

        if (video.videoId == null) {
            return false;
        }

        VideoStateService stateService = VideoStateService.instance(null);
        if (stateService == null) {
            return false;
        }

        State state = stateService.getByVideoId(video.videoId);
        if (state == null) {
            return false;
        }

        if (state.durationMs > 0) {
            return state.positionMs * 100 >= state.durationMs * 90 || state.positionMs * 4 >= state.durationMs;
        }

        return state.positionMs > 120000;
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
    /** Music rows: keep playable tracks only, never playlist/album tiles. */
    private static boolean isMusicTrack(Video video) {
        return video.isLive || video.getDurationMs() > 0 || video.playlistId == null;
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

    public static void setSubscribedChannelIds(java.util.Collection<String> channelIds) {
        sSubscribedChannelIds = channelIds == null ? java.util.Collections.emptySet() : new HashSet<>(channelIds);
    }

    /** New uploads from subscribed channels skip the age and de-duplication cuts. */
    private static boolean isSubscribed(Video video) {
        return video != null && video.channelId != null && sSubscribedChannelIds.contains(video.channelId);
    }
}
