alter table SPRING_AI_CHAT_MEMORY
    add column if not exists sequence_id bigint;

update SPRING_AI_CHAT_MEMORY as memory
set sequence_id = ordered.sequence_id
from (
    select
        ctid,
        row_number() over (
            partition by conversation_id
            order by "timestamp", ctid
        ) - 1 as sequence_id
    from SPRING_AI_CHAT_MEMORY
) as ordered
where memory.ctid = ordered.ctid
  and memory.sequence_id is null;

alter table SPRING_AI_CHAT_MEMORY
    alter column sequence_id set not null;

create index if not exists SPRING_AI_CHAT_MEMORY_CONVERSATION_ID_SEQUENCE_ID_IDX
    on SPRING_AI_CHAT_MEMORY (conversation_id, sequence_id);
