# Sample Notification Flows

This document illustrates how NeuroNotify processes notifications through various scenarios.

## Flow 1: Normal Mode - Social Media Notification

```
┌──────────────────────────────────────────────────────────────┐
│  INCOMING NOTIFICATION                                        │
│  App: Instagram                                               │
│  Title: "john_doe liked your post"                           │
│  Body: "Your photo got 50 likes!"                            │
│  Time: 10:30 AM (weekday)                                    │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  CONTEXT SNAPSHOT                                            │
│  Mode: NORMAL                                                │
│  Location: WORK                                              │
│  Activity: STILL                                             │
│  Screen: ON                                                  │
│  Calendar: No meeting                                        │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  PRIORITY SCORE LOOKUP                                       │
│  Instagram: 35/100 (user often dismisses)                    │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  AI DECISION                                                 │
│  Action: SILENT                                              │
│  Priority: LOW                                               │
│  Reasoning: Low engagement score, work hours                 │
│  Group Key: "social_engagement"                              │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  RESULT                                                      │
│  Original notification cancelled                             │
│  Stored silently in digest for later review                  │
└──────────────────────────────────────────────────────────────┘
```

---

## Flow 2: Meeting Mode - Urgent Slack Message

```
┌──────────────────────────────────────────────────────────────┐
│  INCOMING NOTIFICATION                                        │
│  App: Slack                                                  │
│  Sender: @boss                                               │
│  Title: "Direct Message"                                     │
│  Body: "URGENT: Client waiting in lobby, can you join now?"  │
│  Time: 2:15 PM                                               │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  CONTEXT SNAPSHOT                                            │
│  Mode: MEETING                                               │
│  Location: WORK                                              │
│  Calendar: "Sprint Planning" (ends 3:00 PM)                  │
│  Screen: OFF (in meeting)                                    │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  PRIORITY SCORE LOOKUP                                       │
│  Slack + @boss: 95/100 (always opens)                        │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  AI DECISION                                                 │
│  Action: NOTIFY_NOW                                          │
│  Priority: CRITICAL                                          │
│  Rewritten: "🚨 Boss: Client waiting - join now"             │
│  Reasoning: Urgent keyword + high priority sender            │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  RESULT                                                      │
│  Delivered via CRITICAL channel (bypasses DND)               │
│  Vibration + Sound enabled                                   │
└──────────────────────────────────────────────────────────────┘
```

---

## Flow 3: Sleep Mode - Family Call

```
┌──────────────────────────────────────────────────────────────┐
│  INCOMING NOTIFICATION                                        │
│  App: Phone                                                  │
│  Category: CALL                                              │
│  Title: "Incoming call"                                      │
│  Body: "Mom"                                                 │
│  Time: 11:45 PM                                              │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  CONTEXT SNAPSHOT                                            │
│  Mode: SLEEP                                                 │
│  Time: NIGHT                                                 │
│  Location: HOME                                              │
│  Screen: OFF                                                 │
│  DND: ACTIVE                                                 │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  MODE RULE CHECK                                             │
│  Sleep mode allows: family + emergencies                     │
│  Contact "Mom" = family                                      │
│  Category "CALL" = high priority                             │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  AI DECISION (via mode rules, not LLM)                       │
│  Action: NOTIFY_NOW                                          │
│  Priority: CRITICAL                                          │
│  Reasoning: Family call during sleep - always allow          │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  RESULT                                                      │
│  Bypasses DND                                                │
│  Full ring + vibration                                       │
└──────────────────────────────────────────────────────────────┘
```

---

## Flow 4: Notification Grouping

```
┌──────────────────────────────────────────────────────────────┐
│  NOTIFICATIONS (5 arrives in 10 minutes)                      │
│                                                              │
│  1. Gmail: "Sarah shared a doc"                              │
│  2. Gmail: "Meeting notes from John"                         │
│  3. Gmail: "Amazon: Your order shipped"                      │
│  4. Gmail: "Weekly newsletter"                               │
│  5. Gmail: "Security alert: new sign-in"                     │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  AI ASSIGNS GROUP KEYS                                       │
│                                                              │
│  1. group: "work_email"                                      │
│  2. group: "work_email"                                      │
│  3. group: "shopping"                                        │
│  4. group: "newsletters"                                     │
│  5. group: null (critical, no grouping)                      │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  NOTIFICATION GROUPER                                        │
│                                                              │
│  Group "work_email": 2 notifications                         │
│  Group "shopping": 1 notification                            │
│  Group "newsletters": 1 notification (silenced)              │
│  Ungrouped (critical): 1 notification                        │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  RENDERED NOTIFICATIONS                                      │
│                                                              │
│  ┌────────────────────────────────┐                          │
│  │ 🚨 Gmail Security Alert        │   ← Immediate delivery   │
│  │ New sign-in from Chrome/Mac    │                          │
│  └────────────────────────────────┘                          │
│                                                              │
│  ┌────────────────────────────────┐                          │
│  │ 📧 2 Work Emails               │   ← Grouped summary      │
│  │ Sarah, John                    │                          │
│  └────────────────────────────────┘                          │
│                                                              │
│  Shopping + Newsletter → Silently stored                     │
└──────────────────────────────────────────────────────────────┘
```

---

## Flow 5: Delayed Notification

```
┌──────────────────────────────────────────────────────────────┐
│  INCOMING: Non-urgent message during Deep Focus              │
│  App: WhatsApp                                               │
│  Message: "Hey, want to grab lunch tomorrow?"                │
│  Time: 9:30 AM                                               │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  AI DECISION                                                 │
│  Action: DELAY                                               │
│  Delay Until: 12:00 PM (typical lunch break)                 │
│  Priority: LOW                                               │
└──────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  WorkManager schedules delivery                              │
│  ┌─────────────────────────────┐                             │
│  │ Delay: 2.5 hours            │                             │
│  │ Tag: delayed_notification_x │                             │
│  └─────────────────────────────┘                             │
└──────────────────────────────────────────────────────────────┘
                              │
                         [2.5 hours later]
                              │
                              ▼
┌──────────────────────────────────────────────────────────────┐
│  DelayedNotificationWorker executes                          │
│  Notification rendered at 12:00 PM                           │
│  User sees message during natural break                      │
└──────────────────────────────────────────────────────────────┘
```
