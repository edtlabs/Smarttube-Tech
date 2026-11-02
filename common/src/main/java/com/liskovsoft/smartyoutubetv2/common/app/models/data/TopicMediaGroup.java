package com.liskovsoft.smartyoutubetv2.common.app.models.data;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;

import java.util.List;

/**
 * A single named row built from one topic search.
 */
public class TopicMediaGroup implements MediaGroup {
    private final String mTitle;
    private final List<MediaItem> mItems;

    public TopicMediaGroup(String title, List<MediaItem> items) {
        mTitle = title;
        mItems = items;
    }

    @Override
    public int getType() {
        return MediaGroup.TYPE_SEARCH;
    }

    @Override
    public List<MediaItem> getMediaItems() {
        return mItems;
    }

    @Override
    public String getTitle() {
        return mTitle;
    }

    @Override
    public String getChannelId() {
        return null;
    }

    @Override
    public String getParams() {
        return null;
    }

    @Override
    public String getReloadPageKey() {
        return null;
    }

    @Override
    public String getNextPageKey() {
        return null;
    }

    @Override
    public String getChannelUrl() {
        return null;
    }

    @Override
    public boolean isEmpty() {
        return mItems == null || mItems.isEmpty();
    }
}
