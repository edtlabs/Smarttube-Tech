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
    /** Robotics software and projects may be up to two years old; newest-first keeps recent items first. */
    static final long MAX_ROBOTICS_AGE_MS = 730L * 24 * 60 * 60 * 1000;
    private static final long MAX_SONG_DURATION_MS = 720000L; // 12 min: longer is a mix
    private static final int ROW_VISIBLE_LIMIT = 12;
    private static final int MAX_SHOWN_IDS = 3000;
    private static final Pattern ABSOLUTE_DATE_PATTERN = Pattern.compile("([A-Za-z]{3,9})\\.?\\s+(\\d{1,2})(?:,?\\s+(\\d{4}))?\\b");
    private static final Pattern RELATIVE_DATE_PATTERN = Pattern.compile("(\\d{1,6})\\s+(second|minute|hour|day|week|month|year)s?\\s+ago", Pattern.CASE_INSENSITIVE);
    private static final Pattern ISO_DATE_PATTERN = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})");
    private static final Pattern DAY_FIRST_DATE_PATTERN = Pattern.compile("(\\d{1,2})\\.?\\s+([A-Za-z]{3,9})\\.?,?\\s+(\\d{4})");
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
    private static final Pattern MUSIC_MIX_PATTERN = Pattern.compile("\\b(mix|mixtape|megamix|playlist|compilation|nonstop|non-stop|full album|album|dj set|hour|hours|best of|new music|top music|top\\s*\\d+|greatest hits|throwbacks?|songs? of the|volume\\s*\\d+|vol\\.?\\s*\\d+)\\b", Pattern.CASE_INSENSITIVE);
    /** Food shelves are searches; YouTube pads them with talk shows and music channels. The title must name food. */
    private static final Pattern FOOD_TOPIC_PATTERN = Pattern.compile("\\b(recipes?|cook|cooks|cooking|cooked|chef|food|foods|foodie|meal|meals|meal prep|dish|dishes|kitchen|bake|baking|baked|grill|grilled|grilling|bbq|barbecue|smoker|smoked|dinner|breakfast|brunch|lunch|soup|stew|gumbo|cuisine|restaurant|street food|taste test|mukbang|sauce|seafood|steak|shrimp|crab|lobster|salmon|wings|burger|pasta|pizza|dessert|cake|bread|air fryer|cast iron|soul food|vegan|fried|frying|snack|eggs?|chicken|beef|rice|noodles?|tacos?|curry|cheese|butter|potato\\w*|tomato\\w*|avocado|oats?|pancakes?|waffles?|sandwich\\w*|salad|smoothie|chocolate|ice cream|donuts?|pies?|cookies|brownies|toast|chili|biscuits?|gravy|mac (?:and|&) cheese|collard\\w*|okra)\\b", Pattern.CASE_INSENSITIVE);
    /** Talk and radio shows name the artist but make no music. */
    private static final Pattern TALK_SHOW_PATTERN = Pattern.compile("\\b(breakfast club|vlad ?tv|dj vlad|no jumper|akademiks|drink champs|shade ?45|hot ?97|power ?105|complex news|xxl|genius verified|bet awards|mtv news|radio show|radio station|podcast|talks? shows?|the shop)\\b", Pattern.CASE_INSENSITIVE);
    /** Auto-generated official artist channels ("Artist - Topic"). */
    private static final Pattern TOPIC_CHANNEL_PATTERN = Pattern.compile("\\btopic\\b", Pattern.CASE_INSENSITIVE);
    /** Record labels and VEVO: a title claiming "official" proves nothing. */
    private static final Pattern LABEL_CHANNEL_PATTERN = Pattern.compile("vevo|\\b(records?|recordings|record label|music group|entertainment|universal music|interscope|atlantic records|warner records|sony music|rca records|def jam|republic records|capitol records|columbia records|island records|motown|quality control|top dawg|aftermath|shady records|maybach|epic records|priority records|empire|300 entertainment|young money|ovo sound|grand hustle|freebandz|pglang|pg lang)\\b", Pattern.CASE_INSENSITIVE);
    /** Foreign music by language, scene or label channel. American songs may name any country. */
    private static final Pattern FOREIGN_MUSIC_PATTERN = Pattern.compile("[\\u0400-\\u04FF\\u0590-\\u06FF\\u0900-\\u0DFF\\u0E00-\\u0E7F\\u3040-\\u30FF\\u3400-\\u9FFF\\uAC00-\\uD7AF]|\\b(hindi|bollywood|punjabi|bhojpuri|tamil|telugu|malayalam|kannada|marathi|gujarati|urdu|desi|indian|pakistani|bangladeshi|bengali|sinhala|nepali|afrobeats?|amapiano|naija|k-?pop|j-?pop|c-?pop|mandarin|cantonese|chinese|thai|vietnamese|indonesian|filipino|tagalog|malay|turkish|arabic|persian|hebrew|espanol|espa\u00f1ol|portuguese|latin|reggaeton|corridos?|banda|salsa|bachata|cumbia|merengue|dancehall|reggae|soca|t-series|zee music|saregama|tips official|speed records|sony music india|desi music factory|yrf|aditya music|lahari|mango music|think music|ayngaran|rotana|mazzika|melody music|nogoum|watary|arabica|alam el phan|cairo records|sony music middle east|universal music india|warner music india|sony music china|taihe|yin yue tai)\\b", Pattern.CASE_INSENSITIVE);
    /** A channel that pairs a country/region with a music word ("Dubai Music", "Arab Records"). */
    private static final Pattern FOREIGN_CHANNEL_PATTERN = Pattern.compile("^(?=.*\\b(dubai|arab|arabic|saudi|riyadh|qatar|kuwait|bahrain|oman|jordan|lebanon|beirut|egypt|cairo|morocco|algeria|tunisia|libya|iraq|iran|turkey|istanbul|afghanistan|bangladesh|sri ?lanka|nepal|indonesia|malaysia|philippines|thailand|vietnam|jamaica|caribbean|mexico|brazil|india|pakistan|china|korea|japan)\\b)(?=.*\\b(music|records?|entertainment|media|tv|label|productions?|studios?|channel)\\b).*$", Pattern.CASE_INSENSITIVE);
    /** Video ids from the server watch history (complements the local playback history). */
    private static volatile Set<String> sHistoryIds = java.util.Collections.emptySet();
    /** Title of the Other row built from the user's recommendations. */
    public static final String SIMILAR_ROW_TITLE = "Similar to what you watch";
    public static final String ROBOTICS_ROW_TITLE = "Robotics";
    public static final String CHINA_ROBOTICS_ROW_TITLE = "Robotics from China";
    public static final String DEPIN_ROW_TITLE = "DePIN projects";
    /** Ids offered by the section's current load: rows of one section never repeat a video. */
    private static final Map<Integer, Set<String>> sSectionVideoIds = new HashMap<>();
    /** Channels already shown in the current load of a topic or Music section. */
    private static final Map<Integer, Set<String>> sSectionAuthors = new HashMap<>();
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
            return mVideos == null || mVideos.isEmpty() || (mVideos.size() == 1 && mVideos.get(0).isContinuation());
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
        // Keep remote completion when an older local playback position exists.
        if (stateService != null && video.percentWatched == -1) {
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
        sSectionAuthors.remove(key);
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
        boolean isChinaRoboticsRow = CHINA_ROBOTICS_ROW_TITLE.equals(videoGroup.getTitle());
        boolean isRoboticsRow = ROBOTICS_ROW_TITLE.equals(videoGroup.getTitle());
        boolean isDepinRow = DEPIN_ROW_TITLE.equals(videoGroup.getTitle());
        long maxAgeMs = ROBOTICS_ROW_TITLE.equals(videoGroup.getTitle()) || isChinaRoboticsRow
                ? MAX_ROBOTICS_AGE_MS : MAX_RECENT_AGE_MS;
        Map<String, Integer> authorCounts = new HashMap<>();
        int watched = 0, outdated = 0, offered = 0, notSong = 0, shorts = 0;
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
                    && !isShortBlocked(video, sectionId)
                    && !isAuthorOverused(video, authorCounts, sectionId, isPersonalRow)
                    && (isChinaRoboticsRow || !isAuthorSeenInSection(video, sectionId))
                    && !isOutdated(video, sectionId, maxAgeMs, isDepinRow)
                    && !isAlreadyOffered(video, sectionId)
                    && !isShownInCategory(video, sectionId);

            if (keep && isMusic) {
                // Search rows name the genre in their title; own videos must name it themselves.
                keep = isSong(video) && isMusicGenre(video, videoGroup)
                        && isOfficialMusicVideo(video)
                        && !isTalkShow(video) && !isForeignMusic(video);
                notSong += keep ? 0 : 1;
            }
            if (keep && sectionId == TechSection.TYPE_FOOD) {
                // A food shelf result must name food: searches also return talk shows and music channels.
                keep = isFoodVideo(video);
            }
            if (keep && isChinaRoboticsRow) {
                // The last row is only for complete Chinese build/tutorial videos with English subs or dubs.
                keep = isChinaRoboticsHowTo(video);
            }
            if (keep && isRoboticsRow) {
                // Robotics searches also return general AI/avatar tutorials; require a robot/drone term.
                keep = isRoboticsVideo(video);
            }
            if (keep && isDepinRow) {
                // DePIN searches also return unrelated crypto/health clips; require a DePIN term.
                // The server duration filter is primary; this also removes known sub-four-minute cards.
                keep = isDepinVideo(video) && !isDepinTooShort(video);
            }

            if (!keep) {
                watched += isWatched(video) ? 1 : 0;
                outdated += isOutdated(video, sectionId, maxAgeMs, isDepinRow) ? 1 : 0;
                offered += isAlreadyOffered(video, sectionId) ? 1 : 0;
                shorts += isShortBlocked(video, sectionId) ? 1 : 0;
                continue;
            }

            videoGroup.add(video);
            markOffered(sectionId, video);
            markAuthorShown(sectionId, video);
            countAuthor(video, authorCounts, sectionId);
        }

        Log.d(TAG, "Row '%s' (section %s): %s in, %s kept; dropped watched=%s old/undated=%s repeat=%s notSong=%s shorts=%s",
                videoGroup.getTitle(), sectionId, videos.size(), videoGroup.getSize(), watched, outdated, offered, notSong, shorts);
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
                    && !isShortBlocked(video, sectionId)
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
     * The upload date as YouTube shows it. TV tiles often leave the published field empty, or
     * fill it with a raw value while the info line spells the age out in words
     * ("Channel \u2022 12K views \u2022 3 days ago"), so prefer whichever of the two can be read.
     */
    static String dateTextOf(MediaItem item) {
        if (item == null) {
            return null;
        }
        String info = item.getSecondTitle() != null ? item.getSecondTitle().toString() : null;
        String published = item.getProductionDate();
        if (info != null && parseAgeMs(info) != -1) {
            return info;
        }
        if (published != null && parseAgeMs(published) != -1) {
            return published;
        }
        if (published != null && !published.trim().isEmpty()) {
            return published;
        }
        return info;
    }

    static boolean isOutdated(Video video, int sectionId) {
        return isOutdated(video, sectionId, MAX_RECENT_AGE_MS);
    }

    private static boolean isOutdated(Video video, int sectionId, long maxAgeMs) {
        return isOutdated(video, sectionId, maxAgeMs, false);
    }

    private static boolean isOutdated(Video video, int sectionId, long maxAgeMs, boolean dropUndated) {
        if (video == null || video.mediaItem == null || !isNewestFirstSection(sectionId)) {
            return false;
        }
        long ageMs = parseAgeMs(dateTextOf(video.mediaItem));
        if (ageMs == -1) {
            // DePIN must not admit undated cards; elsewhere an unreadable tile is no proof
            // of age and dropping it can empty a whole shelf. Live tiles stay out.
            return dropUndated || (isStrictSection(sectionId) && video.isLive);
        }
        return ageMs >= maxAgeMs;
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
        // The info line separates its parts with non-breaking spaces.
        String clean = text.replace('\u00A0', ' ').replace('\u202F', ' ').replace('\u2009', ' ');
        Matcher matcher = RELATIVE_DATE_PATTERN.matcher(clean);
        if (!matcher.find()) {
            return parseAbsoluteAgeMs(clean);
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

    /** Absolute dates arrive as "May 3, 2024", "3 May 2024" or "2024-05-03". */
    private static long parseAbsoluteAgeMs(String text) {
        Matcher iso = ISO_DATE_PATTERN.matcher(text);
        if (iso.find()) {
            int month = Integer.parseInt(iso.group(2));
            int day = Integer.parseInt(iso.group(3));
            if (month < 1 || month > 12 || day < 1 || day > 31) {
                return -1L;
            }
            return ageMsOf(Integer.parseInt(iso.group(1)), month - 1, day, false);
        }
        Matcher dayFirst = DAY_FIRST_DATE_PATTERN.matcher(text);
        if (dayFirst.find()) {
            int month = monthIndex(dayFirst.group(2));
            if (month != -1) {
                return ageMsOf(Integer.parseInt(dayFirst.group(3)), month, Integer.parseInt(dayFirst.group(1)), false);
            }
        }
        Matcher matcher = ABSOLUTE_DATE_PATTERN.matcher(text);
        if (!matcher.find()) {
            return -1L;
        }
        int month = monthIndex(matcher.group(1));
        if (month == -1) {
            return -1L;
        }
        boolean hasYear = matcher.group(3) != null;
        int year = hasYear ? Integer.parseInt(matcher.group(3)) : Calendar.getInstance().get(Calendar.YEAR);
        return ageMsOf(year, month, Integer.parseInt(matcher.group(2)), !hasYear);
    }

    /** Age of a calendar date. A yearless date in the future belongs to last year. */
    private static long ageMsOf(int year, int month, int day, boolean guessYear) {
        Calendar now = Calendar.getInstance();
        Calendar date = Calendar.getInstance();
        date.clear();
        date.set(year, month, day);
        if (guessYear && date.after(now)) {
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

    /** YouTube allows Shorts up to three minutes; the topic shelves only show longer, full videos. */
    private static final long SHORTS_MAX_LENGTH_MS = 3 * 60_000L;
    /** Classic Shorts length. Songs often run just over two minutes, so Music stops here. */
    private static final long SHORTS_CLASSIC_LENGTH_MS = 90_000L;
    private static final Pattern SHORTS_HASHTAG_PATTERN = Pattern.compile("(?i)#shorts?\\b");

    /**
     * Shorts belong in the Shorts section. Search returns them as ordinary video tiles, so the
     * shorts badge/style flag is usually missing; fall back to the markers YouTube puts on shorts
     * (hashtag, shorts thumbnail signature, portrait dimensions) and to length on the topic rows.
     */
    private static boolean isShortBlocked(Video video, int sectionId) {
        boolean isMusic = isMusicSection(sectionId);

        if (!isFilteredSection(sectionId) && !isMusic) {
            return false;
        }

        if (video.isShorts || hasShortsMarker(video)) {
            return true;
        }

        MediaItem item = video.mediaItem;
        if (item != null && item.getWidth() > 0 && item.getHeight() > item.getWidth()) {
            return true;
        }

        long lengthMs = video.getDurationMs();

        if (lengthMs <= 0) {
            return false; // unknown length: keep it; the marker checks above already ran
        }

        if (isMusic) {
            return lengthMs <= SHORTS_CLASSIC_LENGTH_MS
                    || (lengthMs <= SHORTS_MAX_LENGTH_MS && video.title != null && video.title.contains("#"));
        }

        return lengthMs <= SHORTS_MAX_LENGTH_MS;
    }

    private static boolean hasShortsMarker(Video video) {
        if (video.title != null && SHORTS_HASHTAG_PATTERN.matcher(video.title).find()) {
            return true;
        }

        return isShortsImage(video.cardImageUrl) || isShortsImage(video.bgImageUrl)
                || isShortsImage(video.altCardImageUrl) || isShortsImage(video.previewUrl);
    }

    private static boolean isShortsImage(String url) {
        return url != null && (url.contains("-AG2CIACgA-") || url.contains("-oaymwEmCIAFEOAD8quKqQMa8AEB-AHOBYAC"));
    }

    /** VEVO, a label, a Topic channel, or the artist's own channel: the channel name appears in the title. */
    private static boolean isOfficialMusicVideo(Video video) {
        String author = video.getAuthor() != null ? video.getAuthor() : "";
        if (author.trim().isEmpty()) {
            return false;
        }
        if (LABEL_CHANNEL_PATTERN.matcher(author).find() || TOPIC_CHANNEL_PATTERN.matcher(author).find()) {
            return true;
        }
        String name = normalizeChannelName(author);
        return name.length() >= 3 && normalizeChannelName(video.title != null ? video.title : "").contains(name);
    }

    private static String normalizeChannelName(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private static final Pattern ROBOTICS_TOPIC_PATTERN = Pattern.compile(
            "\\b(robot|robots|robotic|robotics|humanoid|humanoids|drone|drones|quadcopter|uav|ros|ros2|servo|servos|actuator|actuators|exoskeleton|mechatronics|dji)\\b",
            Pattern.CASE_INSENSITIVE);

    private static boolean isRoboticsVideo(Video video) {
        String title = video.title != null ? video.title : "";
        String author = video.getAuthor() != null ? video.getAuthor() : "";
        return ROBOTICS_TOPIC_PATTERN.matcher(title + " " + author).find();
    }

    private static final Pattern DEPIN_TOPIC_PATTERN = Pattern.compile(
            "\\b(depin|depins)\\b|decentrali[sz]ed physical infrastructure",
            Pattern.CASE_INSENSITIVE);

    private static boolean isDepinVideo(Video video) {
        String title = video.title != null ? video.title : "";
        String author = video.getAuthor() != null ? video.getAuthor() : "";
        return DEPIN_TOPIC_PATTERN.matcher(title + " " + author).find();
    }

    private static boolean isDepinTooShort(Video video) {
        long lengthMs = video.getDurationMs();
        return lengthMs > 0 && lengthMs < 4 * 60_000L;
    }

    private static boolean isFoodVideo(Video video) {
        // Talk shows pass a food word by accident ("The Breakfast Club"), so they go first.
        return !isTalkShow(video) && video.title != null && FOOD_TOPIC_PATTERN.matcher(video.title).find();
    }

    private static boolean isTalkShow(Video video) {
        String title = video.title != null ? video.title : "";
        String author = video.getAuthor() != null ? video.getAuthor() : "";
        return TALK_SHOW_PATTERN.matcher(title).find() || TALK_SHOW_PATTERN.matcher(author).find();
    }

    private static boolean isForeignMusic(Video video) {
        String title = video.title != null ? video.title : "";
        String author = video.getAuthor() != null ? video.getAuthor() : "";
        return FOREIGN_MUSIC_PATTERN.matcher(title).find()
                || FOREIGN_MUSIC_PATTERN.matcher(author).find()
                || FOREIGN_CHANNEL_PATTERN.matcher(author).find();
    }

    /** Final Chinese row: Chinese maker/brand, a complete how-to, with English audio or subtitles. */
    private static final String CHINESE_ROBOTICS_BRANDS = "unitree|waveshare|yahboom|hiwonder|sunfounder|freenove|seeed|dfrobot|elegoo|youyeetoo|so-arm|so101|so-100|ubtech|xiaomi";
    private static final Pattern CHINA_PATTERN = Pattern.compile("\\b(china|chinese|prc|mainland|" + CHINESE_ROBOTICS_BRANDS + ")\\b|[\\x{4E00}-\\x{9FFF}]", Pattern.CASE_INSENSITIVE);
    private static final Pattern HOW_TO_PATTERN = Pattern.compile("\\b(how to|how-to|tutorial|guide|step by step|build|building|built|make|making|handmade|diy|project|assembly|assemble|installation|install|course)\\b|教程|制作|组装|打造|手把手|保姆|从零|入门|安装|开源", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUBTITLE_PATTERN = Pattern.compile("\\b(english|eng sub|sub|subtitle|subtitled|subtitles|caption|captions|cc|dub|dubbed|narrated)\\b|字幕|中英|双语|英语|配音", Pattern.CASE_INSENSITIVE);
    private static final Pattern ENGLISH_CHINESE_BRAND_PATTERN = Pattern.compile("\\b(" + CHINESE_ROBOTICS_BRANDS + ")\\b", Pattern.CASE_INSENSITIVE);

    private static boolean isChinaRoboticsHowTo(Video video) {
        String title = video.title != null ? video.title : "";
        String author = video.getAuthor() != null ? video.getAuthor() : "";
        String text = title + " " + author;
        if (!CHINA_PATTERN.matcher(text).find() || !HOW_TO_PATTERN.matcher(text).find()) {
            return false;
        }
        // Chinese-brand channels publish English tutorials; Chinese-language makers need an explicit
        // English/subtitle/dub marker because search results don't expose caption tracks.
        return ENGLISH_CHINESE_BRAND_PATTERN.matcher(text).find()
                || SUBTITLE_PATTERN.matcher(text).find();
    }

    /** Topic and Music shelves show a channel once per visit, across all of their rows. */
    private static boolean isAuthorSeenInSection(Video video, int sectionId) {
        if (!isTopicSection(sectionId) && !isMusicSection(sectionId)) {
            return false;
        }
        String author = normalizeAuthor(video);
        Set<String> authors = sSectionAuthors.get(Integer.valueOf(sectionId));
        return author != null && authors != null && authors.contains(author);
    }

    private static void markAuthorShown(int sectionId, Video video) {
        if (!isTopicSection(sectionId) && !isMusicSection(sectionId)) {
            return;
        }
        String author = normalizeAuthor(video);
        if (author == null) {
            return;
        }
        Integer key = Integer.valueOf(sectionId);
        Set<String> authors = sSectionAuthors.get(key);
        if (authors == null) {
            authors = new HashSet<>();
            sSectionAuthors.put(key, authors);
        }
        authors.add(author);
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
        Integer count = author == null ? null : counts.get(author);
        return max > 0 && count != null && count >= max;
    }

    private static void countAuthor(Video video, Map<String, Integer> counts, int sectionId) {
        if (maxPerAuthor(sectionId) <= 0) {
            return;
        }
        String author = normalizeAuthor(video);
        if (author != null) {
            Integer count = counts.get(author);
            counts.put(author, count == null ? 1 : count + 1);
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
