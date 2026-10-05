package com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers;

import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.BasePlayerController;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionCategory;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;
import com.liskovsoft.smartyoutubetv2.common.utils.AppDialogUtil;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class HQDialogController extends BasePlayerController {
    private static final String TAG = HQDialogController.class.getSimpleName();
    private static final int VIDEO_FORMATS_ID = 132;
    private static final int AUDIO_FORMATS_ID = 133;
    // NOTE: using map, because same item could be changed time to time
    private final Map<Integer, OptionCategory> mCategories = new LinkedHashMap<>();
    private final Map<Integer, OptionCategory> mCategoriesInt = new LinkedHashMap<>();
    private final Set<Runnable> mHideListeners = new HashSet<>();
    private AppDialogPresenter mAppDialogPresenter;

    @Override
    public void onInit() {
        mAppDialogPresenter = AppDialogPresenter.instance(getContext());
    }

    @Override
    public void onViewResumed() {
        //updateBackgroundPlayback();
    }

    @Override
    public void onButtonClicked(int buttonId, int buttonState) {
        if (buttonId == R.id.lb_control_high_quality) {
            onHighQualityClicked();
        } else if (buttonId == R.id.action_video_quality) {
            onVideoQualityClicked();
        }
    }

    private void onHighQualityClicked() {
        fitVideoIntoDialog();

        addQualityCategories();
        addAudioLanguage();
        addPresetsCategory();
        addVideoZoomCategory();
        addNetworkEngine();
        addVideoBufferCategory();
        addAudioDelayCategory();
        addPitchEffectCategory();
        addSleepTimerCategory();
        //addBackgroundPlaybackCategory();

        appendOptions(mCategoriesInt);
        appendOptions(mCategories);

        mAppDialogPresenter.showDialog(getContext().getString(R.string.playback_settings), this::onDialogHide);
    }

    /**
     * GRTubeYou: the quality button on the control row.
     *
     * <p>Opens the video format list on its own, not the nine-category "extended playback
     * settings" dialog. The button says "quality" and nothing else, so a viewer who pressed
     * it to go from 1440p back to 1080p should land on the list, not on a menu they have to
     * read to find the same list inside.
     *
     * <p>Audio formats are left out on purpose: they are a different decision with a different
     * failure mode, and the button that says "quality" should not be the one that loses sound.
     *
     * <p>ONE ROW PER FORMAT, so the button lands on the list instead of on a row that opens it.
     * Every list type in AppPreferenceManager becomes a Preference row that you press to reach
     * the list underneath, so a radio-list category titled "quality" meant the viewer pressed
     * quality, got "quality", and had to press it again. A flat list cannot do that - there is
     * nothing to expand.
     *
     * <p>Not appending mCategories is deliberate and is the other half of the change. Those
     * categories are contributed by other controllers - that is how "Auto Frame Rate" arrived
     * here - and they land as rows too, so the window titled "Video quality" was also offering
     * an unrelated setting. Auto Frame Rate keeps its own row in Settings -&gt; Player -&gt;
     * Buttons and its own tile in the settings list.
     *
     * <p>The active format is marked with a bullet in the title, because a flat list of buttons
     * has no radio tick of its own and "which resolution am I on" is the one thing the viewer
     * opens this window to find out.
     */
    private void onVideoQualityClicked() {
        if (getPlayer() == null) {
            return;
        }

        List<FormatItem> videoFormats = getPlayer().getVideoFormats();

        // The list is null until ExoPlayer has a video renderer, and empty for audio-only
        // streams. Both were reachable by pressing this button at the wrong moment - right
        // after starting a video, or on a radio stream - and both ended in the same crash:
        // a null list became a radio-list category, and the preference builder dereferenced
        // it. Saying so is the honest outcome, and it cannot crash.
        if (videoFormats == null || videoFormats.isEmpty()) {
            MessageHelpers.showMessage(getContext(), R.string.video_quality_unavailable);
            return;
        }

        fitVideoIntoDialog();

        for (FormatItem format : videoFormats) {
            mAppDialogPresenter.appendSingleButton(formatRow(format));
        }

        mAppDialogPresenter.showDialog(getContext().getString(R.string.action_high_quality), this::onDialogHide);
    }

    /**
     * GRTubeYou: one row for one format, with the active one marked.
     *
     * <p>Built through the FormatItem factory and not the title-taking overloads, because only
     * the former sets the format the row carries back to the player.
     */
    private OptionItem formatRow(FormatItem format) {
        UiOptionItem option = (UiOptionItem) UiOptionItem.from(
                format, this::selectFormatOption, getContext().getString(R.string.option_disabled));

        if (option != null && format.isSelected()) {
            // A bullet rather than a new string resource: it is punctuation, not language, and it
            // has to render the same in every locale. Putting it in strings.xml would mean asking
            // a translator to decide where a marker goes.
            option.setTitle("• " + option.getTitle());
        }

        return option;
    }

    private void addQualityCategories() {
        if (getPlayer() == null) {
            return;
        }

        List<FormatItem> videoFormats = getPlayer().getVideoFormats();
        String videoFormatsTitle = getContext().getString(R.string.title_video_formats);

        List<FormatItem> audioFormats = getPlayer().getAudioFormats();
        String audioFormatsTitle = getContext().getString(R.string.title_audio_formats);

        // Only added when there is something to show. A null list used to be handed straight
        // through to the radio list, where items.size() crashed the app.
        if (videoFormats != null && !videoFormats.isEmpty()) {
            addCategoryInt(OptionCategory.from(
                    VIDEO_FORMATS_ID,
                    OptionCategory.TYPE_RADIO_LIST,
                    videoFormatsTitle,
                    UiOptionItem.from(videoFormats, this::selectFormatOption, getContext().getString(R.string.option_disabled))));
        }

        if (audioFormats != null && !audioFormats.isEmpty()) {
            addCategoryInt(OptionCategory.from(
                    AUDIO_FORMATS_ID,
                    OptionCategory.TYPE_RADIO_LIST,
                    audioFormatsTitle,
                    UiOptionItem.from(audioFormats, this::selectFormatOption, getContext().getString(R.string.option_disabled))));
        }
    }

    private void selectFormatOption(OptionItem option) {
        if (getPlayer() == null) {
            return;
        }

        FormatItem formatItem = UiOptionItem.toFormat(option);

        // toFormat returns null for anything that is not one of our option items, and every
        // line below dereferences it. Losing the tap is better than losing the app.
        if (formatItem == null) {
            return;
        }

        getPlayer().setFormat(formatItem);
        persistFormat(formatItem);

        if (getPlayerData().getFormat(formatItem.getType()).isPreset()) {
            // Preset currently active. Show warning about format reset.
            MessageHelpers.showMessage(getContext(), R.string.video_preset_enabled);
        }

        if (!getPlayer().containsMedia()) {
            getPlayer().reloadPlayback();
        }

        // Make result easily be spotted by the user
        if (formatItem.getType() == FormatItem.TYPE_VIDEO) {
            getPlayer().showOverlay(false);
        }
    }

    private void persistFormat(FormatItem formatItem) {
        if (formatItem.getType() == FormatItem.TYPE_VIDEO) {
            if (!getPlayerData().getFormat(FormatItem.TYPE_VIDEO).isPreset()) {
                getPlayerData().setFormat(formatItem);
            } else {
                getPlayerData().setTempVideoFormat(formatItem);
            }
        } else {
            getPlayerData().setFormat(formatItem);
        }
    }

    private void addVideoBufferCategory() {
        if (getPlayer() == null) {
            return;
        }
        addCategoryInt(AppDialogUtil.createVideoBufferCategory(getContext(),
                () -> getPlayer().restartEngine()));
    }

    private void addAudioDelayCategory() {
        if (getPlayer() == null) {
            return;
        }
        addCategoryInt(AppDialogUtil.createAudioDelayCategory(getContext(),
                () -> getPlayer().restartEngine()));
    }

    private void addPitchEffectCategory() {
        addCategoryInt(AppDialogUtil.createPitchEffectCategory(getContext()));
    }

    private void addSleepTimerCategory() {
        addCategoryInt(AppDialogUtil.createSleepTimerCategory(getContext()));
    }

    private void addAudioLanguage() {
        if (getPlayer() == null) {
            return;
        }
        addCategoryInt(AppDialogUtil.createAudioLanguageCategory(getContext(),
                () -> getPlayer().restartEngine()));
    }

    private void addNetworkEngine() {
        if (getPlayer() == null) {
            return;
        }
        addCategoryInt(AppDialogUtil.createNetworkEngineCategory(getContext(),
                () -> getPlayer().restartEngine()));
    }

    private void onDialogHide() {
        //updateBackgroundPlayback();

        for (Runnable listener : mHideListeners) {
            listener.run();
        }

        mHideListeners.clear();
        mCategories.clear();
        mCategoriesInt.clear();
    }

    //private void updateBackgroundPlayback() {
    //    ViewManager.instance(getContext()).blockTop(null);
    //
    //    if (getPlayer() != null) {
    //        getPlayer().setBackgroundMode(getPlayerData().getBackgroundMode());
    //    }
    //}

    //private void addBackgroundPlaybackCategory() {
    //    OptionCategory category =
    //            AppDialogUtil.createBackgroundPlaybackCategory(getContext(), getPlayerData(), GeneralData.instance(getContext()), this::updateBackgroundPlayback);
    //
    //    addCategoryInt(category);
    //}

    private void addPresetsCategory() {
        addCategoryInt(AppDialogUtil.createVideoPresetsCategory(
                getContext(), () -> {
                    if (getPlayer() == null) {
                        return;
                    }

                    FormatItem format = getPlayerData().getFormat(FormatItem.TYPE_VIDEO);
                    getPlayer().setFormat(format);

                    if (!getPlayer().containsMedia()) {
                        getPlayer().reloadPlayback();
                    }

                    // Make result easily be spotted by the user
                    getPlayer().showOverlay(false);
                }
        ));
    }

    private void addVideoZoomCategory() {
        if (getPlayer() == null) {
            return;
        }

        addCategoryInt(AppDialogUtil.createVideoZoomCategory(
                getContext(), () -> {
                    getPlayer().setResizeMode(getPlayerData().getResizeMode());
                    getPlayer().setZoomPercents(getPlayerData().getZoomPercents());

                    // Make result easily be spotted by the user
                    getPlayer().showOverlay(false);
                }));
    }

    private void removeCategoryInt(int id) {
        mCategoriesInt.remove(id);
    }

    private void addCategoryInt(OptionCategory category) {
        mCategoriesInt.put(category.id, category);
    }

    public void removeCategory(int id) {
        mCategories.remove(id);
    }

    public void addCategory(OptionCategory category) {
        mCategories.put(category.id, category);
    }

    public void addOnDialogHide(Runnable listener) {
        mHideListeners.add(listener);
    }

    public void removeOnDialogHide(Runnable listener) {
        mHideListeners.remove(listener);
    }

    private void appendOptions(Map<Integer, OptionCategory> categories) {
        for (OptionCategory category : categories.values()) {
            mAppDialogPresenter.appendCategory(category);
        }
    }
}
