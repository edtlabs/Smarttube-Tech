package com.liskovsoft.smartyoutubetv2.common.app.models.data;

import com.liskovsoft.mediaserviceinterfaces.ContentService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.sharedutils.rx.RxHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import io.reactivex.Observable;
import io.reactivex.android.schedulers.AndroidSchedulers;

/**
 * The user's own sources: new uploads from subscriptions, videos in the user's playlists and the server watch history.<br/>
 * Home and Other show these; the topic and Music shelves are search-only.
 */
public final class PersonalFeed {
    private static final String TAG = PersonalFeed.class.getSimpleName();
    public static final String ROW_TITLE = "New from your subscriptions & playlists";
    private static final long CACHE_MS = 10 * 60_000L;
    private static final long LOAD_TIMEOUT_S = 12;
    private static final long PLAYLISTS_BUDGET_S = 8;
    private static final int MAX_SUBSCRIPTION_PAGES = 4;
    private static final int MAX_HISTORY_PAGES = 4;
    private static final int MAX_PLAYLISTS = 10;

    private static final Pattern FOOD_PATTERN = Pattern.compile("\\b(recipes?|cook|cooks|cooking|cooked|kitchen|chef|food|foods|foodie|bake|baking|baked|grill|grilled|grilling|bbq|barbecue|smoker|smoked|meal|meals|meal prep|dinner|breakfast|brunch|lunch|soup|stew|gumbo|cuisine|restaurant|street food|taste test|mukbang|sauce|seafood|steak|shrimp|crab|lobster|salmon|wings|burger|pasta|pizza|dessert|cake|bread|air fryer|cast iron|soul food|vegan|eats|fried|frying|dish|dishes|snack)\\b", Pattern.CASE_INSENSITIVE);
    /** The owner's genres only: an "Official Video" of another genre is not Music here. */
    private static final Pattern MUSIC_PATTERN = Pattern.compile("\\b(rap|rapper|r&b|r'n'b|rnb|hip[\\s-]?hop|neo[\\s-]?soul|slow jams?|trap (?:music|rap|beat))\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUSTAINABILITY_PATTERN = Pattern.compile("\\b(off[\\s-]?grid|homestead\\w*|permaculture|food forests?|gardens?|gardening|gardener|compost\\w*|hydroponics?|aquaponics?|herbs?|herbal|medicinal|organic|companion planting|seeds?|regenerative|sustainab\\w*|renewable|solar|rainwater|greenhouses?|soil|farm|farms|farming|orchard|forag\\w*|cabin|tiny house|chickens?|livestock|mushrooms?|beekeeping|bees|ferment\\w*|canning|preserving|self[\\s-]?sufficien\\w*|wind turbine|well water|holistic|natural remed\\w*)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TECHNOLOGY_PATTERN = Pattern.compile("\\b(ai|a\\.i|artificial intelligence|gpt|chatgpt|llms?|openai|claude|gemini|agents?|agentic|robots?|robotics|tech|technology|github|open[\\s-]?source|coding|programming|python|linux|software|hardware|android|raspberry pi|arduino|esp32|3d print\\w*|gadgets?|crypto|bitcoin|btc|ethereum|solana|blockchain|depin|web3|defi|server|homelab|self[\\s-]?hosted|cyber\\w*|hack\\w*|drones?|tesla|electric vehicle|nvidia|gpu|chips?|quantum|automation|smart home|passive income)\\b", Pattern.CASE_INSENSITIVE);

    private static volatile Snapshot sSnapshot;
    private static volatile long sLoadedMs;
    /** The load in flight, shared so switching sections doesn't start it again. */
    private static volatile Observable<Snapshot> sPending;

    private PersonalFeed() {
    }

    public static final class Snapshot {
        /** Subscription uploads first, then playlist items, de-duplicated. */
        public final List<MediaItem> items;
        public final Set<String> historyIds;

        Snapshot(List<MediaItem> items, Set<String> historyIds) {
            this.items = items;
            this.historyIds = historyIds;
        }

        static Snapshot empty() {
            return new Snapshot(Collections.<MediaItem>emptyList(), Collections.<String>emptySet());
        }
    }

    /**
     * Subscriptions, playlists and history load in parallel. A source that fails or is too slow is left out.
     */
    public static Observable<Snapshot> load(ContentService service) {
        Snapshot cached = peek();
        if (cached != null) {
            return Observable.just(cached);
        }

        Observable<Snapshot> pending = sPending;
        if (pending != null) {
            return pending;
        }

        Observable<List<MediaItem>> subscriptions = RxHelper.fromCallable(() -> loadSubscriptions(service))
                .timeout(LOAD_TIMEOUT_S, TimeUnit.SECONDS)
                .onErrorReturnItem(Collections.<MediaItem>emptyList())
                .defaultIfEmpty(Collections.<MediaItem>emptyList());
        Observable<Set<String>> history = RxHelper.fromCallable(() -> loadHistoryIds(service))
                .timeout(LOAD_TIMEOUT_S, TimeUnit.SECONDS)
                .onErrorReturnItem(Collections.<String>emptySet())
                .defaultIfEmpty(Collections.<String>emptySet());
        // Playlists load one by one: keep whatever arrived within the budget.
        Observable<List<MediaItem>> playlists = service.getPlaylistRowsObserve()
                .take(MAX_PLAYLISTS)
                .takeUntil(Observable.timer(PLAYLISTS_BUDGET_S, TimeUnit.SECONDS))
                .toList()
                .toObservable()
                .map(PersonalFeed::flatten)
                .timeout(LOAD_TIMEOUT_S, TimeUnit.SECONDS)
                .onErrorReturnItem(Collections.<MediaItem>emptyList())
                .defaultIfEmpty(Collections.<MediaItem>emptyList());

        pending = Observable.zip(subscriptions, playlists, history, (subs, saved, seen) -> {
            Map<String, MediaItem> unique = new LinkedHashMap<>();
            for (MediaItem item : subs) {
                addUnique(unique, item);
            }
            for (MediaItem item : saved) {
                addUnique(unique, item);
            }
            Snapshot snapshot = new Snapshot(new ArrayList<>(unique.values()), seen);
            // Don't cache a total failure (e.g. offline or signed out), try again next time.
            if (!snapshot.items.isEmpty() || !snapshot.historyIds.isEmpty()) {
                sSnapshot = snapshot;
                sLoadedMs = System.currentTimeMillis();
            }
            Log.d(TAG, "Loaded %s own videos, %s history ids", snapshot.items.size(), snapshot.historyIds.size());
            return snapshot;
        }).observeOn(AndroidSchedulers.mainThread()) // a timeout fallback arrives on a background thread
                .doFinally(() -> sPending = null)
                // Finishes (and fills the cache) even when the section that asked is left meanwhile.
                .replay(1)
                .autoConnect();
        sPending = pending;
        return pending;
    }

    /** The cached snapshot, or null when there is none or it is stale. */
    public static Snapshot peek() {
        Snapshot cached = sSnapshot;
        return cached != null && System.currentTimeMillis() - sLoadedMs < CACHE_MS ? cached : null;
    }

    /** Forces the next {@link #load} to fetch again (account change). */
    public static void invalidate() {
        sSnapshot = null;
        sLoadedMs = 0;
        sPending = null;
    }

    /**
     * The user's own videos for a section. Home gets all of them, Other gets the ones no category claims.
     */
    public static MediaGroup rowFor(Snapshot snapshot, int sectionId) {
        List<MediaItem> items = new ArrayList<>();
        for (MediaItem item : snapshot.items) {
            if (sectionId == MediaGroup.TYPE_HOME || classify(item) == sectionId) {
                items.add(item);
            }
        }
        return new TopicMediaGroup(ROW_TITLE, items);
    }

    /** Category of an own video; {@link TechSection#TYPE_OTHER} when nothing matches. */
    public static int classify(MediaItem item) {
        // Title only: a channel name ("The Breakfast Club") says nothing about the video's topic.
        String text = item.getTitle() != null ? item.getTitle() : "";
        // Music needs a genre word, so it can go first without catching "soul food" or "wings".
        if (MUSIC_PATTERN.matcher(text).find()) {
            return MediaGroup.TYPE_MUSIC;
        }
        if (FOOD_PATTERN.matcher(text).find()) {
            return TechSection.TYPE_FOOD;
        }
        if (SUSTAINABILITY_PATTERN.matcher(text).find()) {
            return TechSection.TYPE_SUSTAINABILITY;
        }
        if (TECHNOLOGY_PATTERN.matcher(text).find()) {
            return TechSection.TYPE_TECHNOLOGY;
        }
        return TechSection.TYPE_OTHER;
    }

    private static List<MediaItem> loadSubscriptions(ContentService service) {
        List<MediaItem> result = new ArrayList<>();
        try {
            MediaGroup group = service.getSubscriptions();
            for (int page = 0; group != null && group.getMediaItems() != null && page < MAX_SUBSCRIPTION_PAGES; page++) {
                result.addAll(group.getMediaItems());
                // The feed is newest-first: once a page reaches past a month, later pages are older still.
                if (reachesPastMonth(group.getMediaItems())) {
                    break;
                }
                group = service.continueGroup(group);
            }
        } catch (Exception e) {
            Log.e(TAG, "Subscriptions unavailable: %s", e.getMessage());
        }
        Log.d(TAG, "Subscriptions: %s videos", result.size());
        return result;
    }

    private static Set<String> loadHistoryIds(ContentService service) {
        Set<String> ids = new HashSet<>();
        try {
            MediaGroup group = service.getHistory();
            for (int page = 0; group != null && group.getMediaItems() != null && page < MAX_HISTORY_PAGES; page++) {
                for (MediaItem item : group.getMediaItems()) {
                    if (item != null && item.getVideoId() != null) {
                        ids.add(item.getVideoId());
                    }
                }
                group = service.continueGroup(group);
            }
        } catch (Exception e) {
            Log.e(TAG, "History unavailable: %s", e.getMessage());
        }
        return ids;
    }

    private static List<MediaItem> flatten(List<List<MediaGroup>> rows) {
        List<MediaItem> result = new ArrayList<>();
        for (List<MediaGroup> groups : rows) {
            if (groups == null) {
                continue;
            }
            for (MediaGroup group : groups) {
                if (group != null && group.getMediaItems() != null) {
                    result.addAll(group.getMediaItems());
                }
            }
        }
        return result;
    }

    private static boolean reachesPastMonth(List<MediaItem> items) {
        for (int i = items.size() - 1; i >= 0; i--) {
            MediaItem item = items.get(i);
            long ageMs = item != null ? VideoGroup.parseAgeMs(VideoGroup.dateTextOf(item)) : -1;
            if (ageMs != -1) {
                return ageMs >= VideoGroup.MAX_RECENT_AGE_MS;
            }
        }
        return false;
    }

    private static void addUnique(Map<String, MediaItem> unique, MediaItem item) {
        if (item != null && item.getVideoId() != null && !unique.containsKey(item.getVideoId())) {
            unique.put(item.getVideoId(), item);
        }
    }
}
