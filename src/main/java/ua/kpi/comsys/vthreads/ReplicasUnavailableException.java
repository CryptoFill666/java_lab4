package ua.kpi.comsys.vthreads;

/** Усі репліки завершилися помилкою, жодної успішної відповіді немає. */
public class ReplicasUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ReplicasUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
