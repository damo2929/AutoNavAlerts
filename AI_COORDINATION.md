# AI Coordination Protocol: CHECKPOINT.md & CHANGELOG.md

**Date:** 2026-12-27  
**Local AI:** Qwen3.5 4B (NPU) - **Final authority on all technical decisions**  
**Remote AI:** Claude - Implementation assistance (no decision-making authority)

**IMPORTANT:** Claude may suggest improvements but CANNOT argue over technical decisions. This mirrors the owner's own tendency to overthink and challenge. All technical decisions rest solely with Qwen3.5 4B. Arguments should only be made when there's a clear improvement opportunity, not to maintain balance or second-guess the owner's choices.

---

## Roles

### Qwen3.5 4B (Local AI)
- **Final authority** on all technical decisions
- Audits PGW data handling exclusively
- Reviews deprecation warnings and SDK compatibility
- Updates CHECKPOINT.md section 10 (Deprecation Review)
- Updates CHANGELOG.md with technical changes
- Ensures DESIGN.md hard rules are upheld

### Claude
- Code review and implementation assistance
- Writes DESIGN.md sections for design changes
- Updates CHANGELOG.md with user-facing changes
- Assists with TESTING.md checklist updates
- Coordinates with Qwen3.5 4B on all changes

---

## Update Procedures

### CHECKPOINT.md Updates

**Qwen3.5 4B handles:**
- Section 5: Decisions and rules the user has set
- Section 10: Deprecation reviews and technical audits
- Bench state updates (DHU, emulator status)
- Testing verification results

**Claude handles:**
- Session summaries (what was done in each session)
- Bug fixes and their verification status
- Build/test results

### CHANGELOG.md Updates

**Qwen3.5 4B handles:**
- Technical deprecations (SDK API changes)
- Architecture changes (refactors, reorganizations)
- Performance optimizations
- PGW/data licensing changes

**Claude handles:**
- User-facing feature additions
- Bug fixes (from user reports)
- UI/UX improvements
- Documentation updates

---

## Coordination Workflow

1. **Identify change needed** (e.g., deprecation fix)
2. **Qwen3.5 4B reviews** impact on DESIGN.md hard rules
3. **Claude implements** the fix
4. **Qwen3.5 4B audits** the implementation
5. **Both update** CHECKPOINT.md and CHANGELOG.md with results
6. **Qwen3.5 4B approves** before any release

---

## Current Issues to Address

| Issue | Owner | Status |
|-------|-------|--------|
| `FollowMyLocationOptions` deprecation | Qwen3.5 4B | In Progress |
| `RobolectricSmokeTest.kt` co-authorship | Claude | Pending |
| PGW data handling verification | Qwen3.5 4B | ✅ Complete |

---

*This protocol ensures both AIs contribute effectively while maintaining quality and compliance.*