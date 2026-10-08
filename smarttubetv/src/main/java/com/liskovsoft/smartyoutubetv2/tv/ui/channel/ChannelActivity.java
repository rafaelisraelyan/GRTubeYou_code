package com.liskovsoft.smartyoutubetv2.tv.ui.channel;

import android.os.Bundle;
import androidx.fragment.app.FragmentTransaction;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.LeanbackActivity;

public class ChannelActivity extends LeanbackActivity {
    private static final String TAG = ChannelActivity.class.getSimpleName();
    private ChannelFragment mFragment;

    /**
     * GRTubeYou: the host for the channel screen.
     *
     * <p>The fragment is added in code rather than declared with a {@code <fragment>} tag in
     * fragment_channel.xml, because that file is now the screen's own layout - a LinearLayout with a
     * fixed header zone, a fixed hero zone and one content zone - and a {@code <fragment>} tag can
     * only be the root of a layout. The old layout had nothing but the tag, so the two were the same
     * file; they are not any more.
     *
     * <p>The activity still hosts the fragment, still extends the same LeanbackActivity, and still
     * hands navigation back through the same path. Only the instantiation moved.
     */
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_channel);

        if (savedInstanceState == null) {
            mFragment = new ChannelFragment();

            FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
            transaction.replace(R.id.channel_fragment_container, mFragment);
            transaction.commit();
        } else {
            // Recreation must find the SAME instance, not a second one, or the second would set its
            // own view on the presenter and the first would be left driving a detached screen.
            mFragment = (ChannelFragment) getSupportFragmentManager()
                    .findFragmentById(R.id.channel_fragment_container);
        }
    }

    @Override
    public void finishReally() {
        super.finishReally();

        if (mFragment != null) {
            mFragment.onFinish();
        }
    }
}