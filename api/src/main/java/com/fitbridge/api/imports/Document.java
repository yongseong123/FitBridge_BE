package com.fitbridge.api.imports;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 화면이 보낸 메모 하나 */
record Document(
        @NotNull(message = "메모 구분값이 필요합니다.")
        @Pattern(regexp = "[A-Za-z0-9_-]{1,40}", message = "메모 구분값은 영문, 숫자, -, _로 40자까지 쓸 수 있습니다.")
        String documentId,
        @NotBlank(message = "메모를 입력해 주세요.")
        @Size(max = Document.MAX_TOTAL_LENGTH, message = "메모는 200,000자까지 쓸 수 있습니다.")
        String content) {

    static final int MAX_COUNT = 10;
    static final int MAX_TOTAL_LENGTH = 200_000;

    /** 로그에 메모가 남지 않도록 원문을 뺀다. */
    @Override
    public String toString() {
        return "Document[documentId=" + documentId + ", content=(생략)]";
    }

    /** 함께 보낸 메모의 구분값이 서로 다르고 글자 수의 합이 상한을 넘지 않아야 한다. */
    @Target(ElementType.FIELD)
    @Retention(RetentionPolicy.RUNTIME)
    @Constraint(validatedBy = TogetherValidator.class)
    @interface ValidTogether {

        String message() default "메모의 구분값은 서로 달라야 하고, 모두 합쳐 200,000자까지 쓸 수 있습니다.";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};
    }

    static class TogetherValidator implements ConstraintValidator<ValidTogether, List<Document>> {

        @Override
        public boolean isValid(List<Document> documents, ConstraintValidatorContext context) {
            if (documents == null) {
                return true;
            }
            Set<String> ids = new HashSet<>();
            long length = 0;
            for (Document document : documents) {
                // 비어 있는 값은 각 필드의 조건이 알린다.
                if (document == null || document.documentId == null || document.content == null) {
                    continue;
                }
                length += document.content.length();
                if (!ids.add(document.documentId)) {
                    return false;
                }
            }
            // 하나가 혼자 상한을 넘은 것은 그 메모의 오류로 알린다.
            return length <= MAX_TOTAL_LENGTH || documents.size() == 1;
        }
    }
}
