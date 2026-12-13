package com.example.anime.ui.notifications;

import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import com.example.anime.R;

public final class HomeNotificationsButton {
    private final HomeInboxSession session;

    public HomeNotificationsButton(View root) {
        View button = root.findViewById(R.id.homeNotificationsButton);
        TextView count = root.findViewById(R.id.homeNotificationsCount);
        button.setOnClickListener(view -> view.getContext().startActivity(
                new Intent(view.getContext(), HomeInboxActivity.class)));

        session = new HomeInboxSession(root.getContext(), (entries, failed, loading) -> {
            int unread = 0;
            for (HomeInboxStore.Entry entry : entries) if (isUnread(entry)) unread++;
            count.setVisibility(unread == 0 ? View.GONE : View.VISIBLE);
            count.setText(unread > 99 ? root.getResources().getString(R.string.home_inbox_count_limit) : Integer.toString(unread));
            button.setContentDescription(unread == 0 ? root.getResources().getString(R.string.home_inbox_title)
                    : root.getResources().getQuantityString(R.plurals.home_inbox_unread, unread, unread));
        });
    }

    private boolean isUnread(HomeInboxStore.Entry entry) {
        return session.isUnread(entry);
    }

    public void setVisible(boolean visible) {
        if (visible) session.start();
        else session.stop();
    }
}
