# Agent cards, approvals and alert replies (0.19.3)

Checked against the host source at `06ac45b1`. The phone adds no host fields.

## Questions

`answerChoices` carries 1 to 6 options and a `multiple` flag, with no control type. The phone picks a control
from the labels and always submits the host's original option IDs.

| Options | Control |
| --- | --- |
| Yes/No or On/Off pair | Switch with both labels as targets, starting unanswered |
| Ascending plain numbers | Slider that snaps to the options, starting unanswered |
| 2 to 4 short labels | Connected segments, or toggle chips when `multiple` |
| Descriptions, long labels, 5 or more | Radio or checkbox rows |

Free sliders, date pickers and typed forms need a host contract that does not exist. Malformed, duplicate,
expired or stale questions show a notice and cannot be submitted.

## Approvals

- Gmail, Outlook and Slack need a complete, valid destination and body.
- Other apps need 1 to 6 distinct fields and a full body.
- MCP approvals arrive with an empty `app` and `slug` and no fields or body (`approvalTitle` and
  `approvalContent` in `src/server/action-presentation.ts`). Saved sign-ins, browser steps and Nod settings
  look identical. The phone answers one only when its title is a single English read, such as "Check Monid",
  and the question text is present. All other cases link to the paired site.
- Sign-in, credential, secret, payment, truncated or withheld content is never approved on the phone.

The read check relies on wording the host drafted. It is not proof that a tool is read-only.

## Alerts

Previews are private on the lock screen. Text that looks sensitive or contains a likely code stays generic.
Approve and Decline open a review that fetches the card again. Reply sends inline after the phone is unlocked
and the host confirms the same message, chat and session. A lost response is never retried automatically.
These actions do not need Firebase. Without it, polling runs about every 15 minutes.
