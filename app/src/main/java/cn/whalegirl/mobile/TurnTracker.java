package cn.whalegirl.mobile;

/**
 * 只有刚发出的右气泡下方连续两帧稳定的左气泡才算新一轮。
 * 切换到旧消息或滚出当前发言边界时，不重新认领另一个右气泡。
 */
final class TurnTracker {
    static final class Header {
        private long lost=-1;
        boolean ready(long time,boolean exact) {
            if (exact) lost=-1;
            else if (lost<0) lost=time;
            return exact;
        }
        boolean expired(long time){return lost>=0 && time-lost>=20000;}
    }
    enum State { WAIT_SENT, READY, UNSTABLE, NEW, BUSY, OLD, LOST }
    private long candidate,anchor,pending,consumed,first;
    private int missing;
    State inspect(long now,long right,boolean rightLatest,long left,boolean below) {
        if (anchor==0) {
            if (rightLatest && right!=0) {anchor=right;return State.READY;}
            return State.WAIT_SENT;
        }
        if (anchor!=right) {
            candidate=0;
            return ++missing>=2 ? State.LOST : State.UNSTABLE;
        }
        missing=0;
        if (rightLatest || !below || left==0) {candidate=0;return State.READY;}
        if (left==consumed) return State.OLD;
        if (candidate!=left) {candidate=left;first=now;return State.UNSTABLE;}
        if (pending!=0) return State.BUSY;
        if (now-first<600) return State.UNSTABLE;
        pending=left;
        return State.NEW;
    }
    boolean stillCurrent(long id) {
        return id!=0 && id==pending && id==candidate && missing==0;
    }
    void done(long id) { if (id==pending) {consumed=id; pending=0;} }
    void release(long id) { if (id==pending) pending=0; }
}
