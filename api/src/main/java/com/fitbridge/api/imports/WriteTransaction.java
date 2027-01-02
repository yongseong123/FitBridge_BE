package com.fitbridge.api.imports;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 기록을 바꾸는 트랜잭션.
 *
 * <p>MySQL의 기본 격리 수준은 줄을 지울 때 번호 사이의 빈자리까지 잠근다. 번호가 이웃한 기록을 바꾸는 두 사용자가 서로의 자리를
 * 기다리다 한쪽이 취소되므로, 바꾸는 줄만 잠그는 READ COMMITTED를 쓴다. 한 사용자의 변경은 {@code Users.lock}이 차례대로 처리한다.
 */
@Component
class WriteTransaction extends TransactionTemplate {

    WriteTransaction(PlatformTransactionManager transactions) {
        super(transactions);
        setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }
}
