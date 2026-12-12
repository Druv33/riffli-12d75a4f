package app.riffli;

/**
 * One panel session owns both lanes. A late response may finish its own lane only. All mutations
 * are made by the main thread. Workers only read the volatile ticket.
 */
final class PanelState<T> {
    static final String REPLY = "reply", ASSISTANT = "assistant";

    static final class Lane<T> {
        volatile int ticket;
        T result;
        boolean busy;
        String draft = "", status = "", progress = "", context = "";

        void reset() {
            ticket = 0;
            busy = false;
            result = null;
            draft = status = progress = context = "";
        }
    }

    private int serial;
    volatile String mode = REPLY;
    final Lane<T> reply = new Lane<>(), assistant = new Lane<>();

    Lane<T> lane(String name) {
        return REPLY.equals(name) ? reply : assistant;
    }

    Lane<T> current() {
        return lane(mode);
    }

    int begin(String progress) {
        Lane<T> lane = current();
        lane.progress = progress;
        lane.status = "";
        lane.result = null;
        lane.busy = true;
        return lane.ticket = ++serial;
    }

    boolean owns(String name, int ticket) {
        return ticket > 0 && lane(name).ticket == ticket;
    }

    boolean visible(String name, int ticket) {
        return name.equals(mode) && owns(name, ticket);
    }

    boolean complete(String name, int ticket, T data, String info) {
        if (!owns(name, ticket)) return false;
        Lane<T> lane = lane(name);
        lane.result = data;
        lane.busy = false;
        lane.status = info;
        return visible(name, ticket);
    }

    void close() {
        reply.reset();
        assistant.reset();
    }
}
