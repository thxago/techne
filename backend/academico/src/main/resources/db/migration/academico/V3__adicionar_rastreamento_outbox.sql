alter table academico.outbox_matriculas
    add column traceparent varchar(55)
        check (traceparent ~ '^00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}$');
