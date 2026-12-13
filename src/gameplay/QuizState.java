package gameplay;

public enum QuizState {

    RUNNING,
    PAUSED,
    COMPLETED,
    QUIT;

    public boolean isFinished() {
        return this == COMPLETED || this == QUIT;
    }

    public boolean canAnswer() {
        return this == RUNNING;
    }

    public boolean canMoveTo(QuizState next) {

        if (next == null) {
            return false;
        }

        switch (this) {
            case RUNNING:
                return next == PAUSED
                    || next == COMPLETED
                    || next == QUIT;

            case PAUSED:
                return next == RUNNING
                    || next == QUIT;

            default: 
                return false;
        }
    }
}