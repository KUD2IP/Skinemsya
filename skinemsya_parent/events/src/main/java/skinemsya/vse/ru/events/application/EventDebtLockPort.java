package skinemsya.vse.ru.events.application;

public interface EventDebtLockPort {

    boolean hasLockedDebts(long eventId);

    boolean hasAnyDebts(long eventId);
}
