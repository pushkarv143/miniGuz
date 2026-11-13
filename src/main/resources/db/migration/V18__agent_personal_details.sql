-- =====================================================================
-- V18: agent personal details
--
-- Brings back the fields of the original agent registration
-- (AgentRegistrationReq / ChannelUser): date of birth, gender, marital
-- status, occupation, extra contact numbers, language and the kind of
-- broker the agent is. The agent's address goes in the shared
-- addresses table, like a customer's.
-- =====================================================================

ALTER TABLE agent_profiles
    ADD COLUMN date_of_birth       DATE,
    ADD COLUMN gender              VARCHAR(10)  CHECK (gender IN ('MALE', 'FEMALE', 'OTHER')),
    ADD COLUMN marital_status      VARCHAR(10)  CHECK (marital_status IN ('SINGLE', 'MARRIED', 'DIVORCED', 'WIDOWED')),
    ADD COLUMN occupation          VARCHAR(100),
    ADD COLUMN whatsapp_no         VARCHAR(20),
    ADD COLUMN alternate_no        VARCHAR(20),
    ADD COLUMN preferred_language  VARCHAR(10)  NOT NULL DEFAULT 'en',
    -- The old userRoleType: does the agent bring in land, buyers, or both?
    ADD COLUMN agent_type          VARCHAR(20)  CHECK (agent_type IN ('PLOT_LISTING', 'PLOT_SELLING', 'BOTH'));
