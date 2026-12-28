package org.rch.register.domain

enum class PwStatus { ACTIVE_ANC, DELIVERED_PNC_HBNC, ABORTION, MIGRATED_OUT, CLOSED }
enum class PreviousDelivery { NONE, NORMAL, LSCS, ASSISTED }
enum class TestResult { NOT_DONE, NEGATIVE, POSITIVE }
enum class SugarTest { DIPSI_2HR, RBS, FBS, OGTT, NONE }
enum class UrineLevel { NOT_DONE, NIL, TRACE, PLUS_1, PLUS_2, PLUS_3, PLUS_4 }
enum class TdDose { NONE, TD_1, TD_2, TD_BOOSTER }
enum class UsgType { DATING, NT_NB, ANOMALY_LEVEL_2, GROWTH_DOPPLER, OTHER }
enum class DeliveryPlace { HOME, PHC, CHC, SDH, DH, MEDICAL_COLLEGE, PRIVATE }
enum class DeliveryMode { NORMAL, LSCS, ASSISTED }
enum class OutcomeType { LIVE_BIRTH, STILLBIRTH, IUD, MIXED }
enum class Sex { FEMALE, MALE, UNDETERMINED }
enum class FollowUpStatus { PENDING, DONE, SKIPPED }
enum class SyncState { PENDING_PUSH, SYNCED }
