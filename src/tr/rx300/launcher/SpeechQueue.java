package tr.rx300.launcher;

import java.util.ArrayDeque;
import java.util.Iterator;

/** Tek oynatıcı için sıra ve aşama denetimi. Tüm çağrılar ana iş parçacığından gelir. */
final class SpeechQueue {
    enum Stage { ENGINE, SYNTHESIS, PREPARING, PLAYING }

    static final class Job {
        final long id, queuedAt;
        final String text;
        final boolean nav;
        Stage stage = Stage.ENGINE;

        Job(long id, long queuedAt, String text, boolean nav) {
            this.id = id;
            this.queuedAt = queuedAt;
            this.text = text;
            this.nav = nav;
        }
    }

    private static final long MAX_WAIT_MS = 15000;
    private static final int CAPACITY = 8;
    private final ArrayDeque<Job> feedback = new ArrayDeque<>();
    private final ArrayDeque<Job> navigation = new ArrayDeque<>();
    private long serial;
    private boolean listening;
    private Job active;

    Job submit(String text, boolean nav, long now) {
        if (nav && duplicate(text)) return null;
        if (nav && navigation.size() >= 2) navigation.pollFirst();
        if (feedback.size() + navigation.size() >= CAPACITY) return null;
        Job job = new Job(++serial, now, text, nav);
        (nav ? navigation : feedback).addLast(job);
        return job;
    }

    private boolean duplicate(String text) {
        if (active != null && active.nav && active.text.equals(text)) return true;
        for (Job job : navigation) if (job.text.equals(text)) return true;
        return false;
    }

    Job take() {
        if (listening || active != null) return null;
        active = feedback.isEmpty() ? navigation.pollFirst() : feedback.pollFirst();
        return active;
    }

    static boolean expired(Job job, long now) {
        return now - job.queuedAt >= MAX_WAIT_MS;
    }

    Job active() {
        return active;
    }

    boolean at(long id, Stage stage) {
        return active != null && active.id == id && active.stage == stage;
    }

    boolean advance(long id, Stage from, Stage to) {
        if (!at(id, from) || to.ordinal() != from.ordinal() + 1) return false;
        active.stage = to;
        return true;
    }

    boolean finish(long id) {
        if (active == null || active.id != id) return false;
        active = null;
        return true;
    }

    void setListening(boolean on) {
        listening = on;
    }

    boolean busy() {
        return listening || active != null || !feedback.isEmpty() || !navigation.isEmpty();
    }

    Iterator<Job> pendingNavigation() {
        return navigation.iterator();
    }
}
