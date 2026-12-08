package com.xabber.android.ui.widget;

import android.content.Context;
import android.os.Bundle;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import android.text.Html;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import com.amulyakhare.textdrawable.util.ColorGenerator;
import com.xabber.android.R;
import com.xabber.android.data.database.MessageDatabaseManager;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.roster.RosterManager;
import com.xabber.android.ui.color.ColorManager;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import io.realm.RealmResults;
import io.realm.RealmChangeListener;

public class ForwardPanel extends Fragment {

    private static final String ARG_FORWARDED_IDS = "forwardedIds";
    private TextView tvForwardedFrom;
    private TextView tvForwardedText;
    private ImageView ivCloseForwardPanel;
    private OnCloseListener listener;
    private RealmResults<MessageItem> messages;
    private final RealmChangeListener<RealmResults<MessageItem>> previewChanged = this::updatePreview;

    public interface OnCloseListener {
        void onClose();
    }

    public static ForwardPanel newInstance(List<String> forwardedIds) {
        ForwardPanel panel = new ForwardPanel();
        Bundle args = new Bundle();
        args.putStringArrayList(ARG_FORWARDED_IDS, new ArrayList<>(forwardedIds));
        panel.setArguments(args);
        return panel;
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        if (getParentFragment() instanceof OnCloseListener) {
            listener = (OnCloseListener) getParentFragment();
        } else {
            throw new ClassCastException("must implement OnCloseListener");
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.view_chat_forward, container, false);

        tvForwardedText = view.findViewById(R.id.tvForwardedText);
        tvForwardedFrom = view.findViewById(R.id.tvForwardedFrom);
        ivCloseForwardPanel = view.findViewById(R.id.ivCloseForwardPanel);

        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = getArguments();
        List<String> forwardedIds = args == null ? null : args.getStringArrayList(ARG_FORWARDED_IDS);
        if (forwardedIds != null && !forwardedIds.isEmpty()) {
            messages =
                    MessageDatabaseManager.getInstance().getRealmUiThread().where(MessageItem.class)
                            .in(MessageItem.Fields.UNIQUE_ID, forwardedIds.toArray(new String[0])).findAll();
            updatePreview(messages);
            messages.addChangeListener(previewChanged);
        }

        ivCloseForwardPanel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onClose();
            }
        });
    }

    @Override public void onDestroyView() {
        if (messages != null && messages.isValid()) messages.removeChangeListener(previewChanged);
        messages = null;
        super.onDestroyView();
    }

    private void updatePreview(RealmResults<MessageItem> forwardedMessages) {
        if (forwardedMessages.isEmpty()) {
            tvForwardedFrom.setText(null);
            tvForwardedText.setText(null);
            return;
        }
        tvForwardedFrom.setText(Html.fromHtml(getNames(forwardedMessages)));
        MessageItem first = forwardedMessages.get(0);
        String text = first.getText();
        if (forwardedMessages.size() == 1 && (text == null || text.isBlank())
                && (first.isImage() || (first.haveAttachments() && first.getAttachments().first().isImage()))) {
            tvForwardedText.setText(R.string.ng_chat_preview_photo);
        } else if (forwardedMessages.size() > 1 || text == null || text.trim().isEmpty()) {
            tvForwardedText.setText(getString(R.string.forwarded_messages_count, forwardedMessages.size()));
        } else {
            tvForwardedText.setText(text);
        }
    }

    private String getNames(RealmResults<MessageItem> messages) {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        for (MessageItem message : messages) {
            String name = RosterManager.getDisplayAuthorName(message);
            int color = ColorManager.changeColor(ColorGenerator.MATERIAL.getColor(name), 0.8f);
            names.add("<font color='#" + Integer.toHexString(color).substring(2) + "'>" + TextUtils.htmlEncode(name) + "</font>");
        }

        return TextUtils.join(", ", names);
    }
}
