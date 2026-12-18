package skinemsya.vse.ru.events.domain.exception;

import skinemsya.vse.ru.common.domain.ErrorCode;

public class EventCannotRevertToDraftException extends EventsDomainException {

    public EventCannotRevertToDraftException() {
        super("Нельзя вернуть сбор в подготовку после фиксации сумм участников");
    }

    @Override
    public ErrorCode errorCode() {
        return ErrorCode.DOMAIN_RULE_VIOLATION;
    }
}
