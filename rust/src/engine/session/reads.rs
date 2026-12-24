//! What was read of each text channel, and the last message in each: what the list of channels
//! shows. The server keeps no read mark for channels, so this phone keeps its own, and on each
//! connection compares it with the channels' latest page: what arrived while away shows as new.

use super::super::render::{self, Names};
use super::{Engine, Handle, Link, Session};
use crate::core::types::*;
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use std::collections::HashMap;
use std::path::{Path, PathBuf};

/// How many channels are asked for their latest page at once.
const AT_ONCE: usize = 4;
/// How much of a message its channel's row has room for.
const PREVIEW_CHARS: usize = 90;

/// The newest message read of each channel, by account and server, as kept in `reads.json`.
#[derive(Default, Serialize, Deserialize)]
struct File(HashMap<String, HashMap<ChannelId, MessageId>>);

fn path() -> PathBuf {
    crate::core::settings::data_dir().join("reads.json")
}

fn load(path: &Path) -> File {
    std::fs::read(path).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or_default()
}

/// A channel's last message, as its row in the list says it.
#[derive(Clone, Debug, PartialEq)]
pub struct Latest {
    pub id: MessageId,
    pub user_id: Option<UserId>,
    pub nickname: Option<String>,
    pub text: String,
    pub at: i64,
}

/// What a page says about a channel, given how far it was read.
#[derive(Debug, PartialEq)]
struct Missed {
    /// How far it counts as read now.
    mark: MessageId,
    unread: bool,
    mentions: u32,
}

/// Your own message counts as having read what came before it, whichever device it was sent from.
/// With no mark (the first time here), the history is not news.
fn missed(page: &[Message], mark: Option<MessageId>, me: UserId) -> Option<Missed> {
    let last = page.last()?.id;
    let Some(mark) = mark else {
        return Some(Missed { mark: last, unread: false, mentions: 0 });
    };
    let own = page.iter().rev().find(|m| m.user_id == Some(me)).map_or(mark, |m| m.id);
    let mark = mark.max(own);
    let new = || page.iter().filter(|m| m.id > mark);
    let mentions = new().filter(|m| m.mentions_everyone || m.mentions.contains(&me)).count();
    Some(Missed { mark, unread: new().next().is_some(), mentions: mentions as u32 })
}

/// The first line of a message, without its markdown.
fn preview(m: &Message, names: &Names) -> String {
    let body = render::body(&m.body, names);
    let blocks = body["blocks"].as_array().map(Vec::as_slice).unwrap_or_default();
    let line = blocks.iter().find_map(|b| {
        let text = match b["text"].as_str() {
            Some(code) => code.lines().next().unwrap_or_default().to_string(),
            None => b["lines"].as_array()?.iter().map(plain).find(|l| !l.trim().is_empty())?,
        };
        Some(text.trim().to_string()).filter(|t| !t.is_empty())
    });
    let text = line.or_else(|| m.attachment_name.as_ref().map(|n| format!("📎 {n}"))).unwrap_or_default();
    text.chars().take(PREVIEW_CHARS).collect()
}

fn plain(line: &Value) -> String {
    let spans = line.as_array().map(Vec::as_slice).unwrap_or_default();
    spans
        .iter()
        .map(|s| match s["name"].as_str() {
            Some(emoji) => format!(":{emoji}:"),
            None => ["text", "code", "mention"].iter().find_map(|k| s[*k].as_str()).unwrap_or_default().to_string(),
        })
        .collect()
}

impl Session {
    fn reads_key(&self) -> String {
        format!("{}#{}", self.api.base().trim_end_matches('/').to_lowercase(), self.me.nickname.to_lowercase())
    }

    pub(super) fn load_reads(&mut self) {
        let key = self.reads_key();
        self.read = load(&path()).0.remove(&key).unwrap_or_default();
    }

    /// Kept when the app leaves the screen and when a chat closes, not at each message.
    pub fn save_reads(&mut self) {
        if !std::mem::take(&mut self.reads_moved) {
            return;
        }
        let at = path();
        let mut file = load(&at);
        file.0.insert(self.reads_key(), self.read.clone());
        // Written beside and moved over it: the phone may end the app halfway.
        let beside = at.with_extension("json.new");
        let written = serde_json::to_vec(&file)
            .map_err(std::io::Error::other)
            .and_then(|b| std::fs::write(&beside, b))
            .and_then(|()| std::fs::rename(&beside, &at));
        if let Err(e) = written {
            log::warn!("reads.json: {e}");
        }
    }

    fn mark_read(&mut self, id: ChannelId, upto: MessageId) {
        let mark = self.read.entry(id).or_insert(0);
        if upto > *mark {
            *mark = upto;
            self.reads_moved = true;
        }
    }

    /// All of a channel read, as far as is known of it.
    pub(super) fn read_all(&mut self, id: ChannelId) {
        self.unread.remove(&id);
        self.mentioned.remove(&id);
        if let Some(last) = self.latest.get(&id).map(|l| l.id) {
            self.mark_read(id, last);
        }
    }

    fn note_latest(&mut self, m: &Message) {
        if self.latest.get(&m.channel_id).is_some_and(|l| l.id > m.id) {
            return;
        }
        let names = Names { emojis: &self.emojis, users: &self.users, me: self.me.id };
        let latest = Latest {
            id: m.id,
            user_id: m.user_id,
            nickname: m.nickname.clone(),
            text: preview(m, &names),
            at: m.created_at,
        };
        self.latest.insert(m.channel_id, latest);
    }

    /// A message arrived in a channel: its row, and whether it is news.
    pub(super) fn note_message(&mut self, m: &Message) {
        self.note_latest(m);
        if m.user_id == Some(self.me.id) || self.viewing == Some(m.channel_id) {
            self.read_all(m.channel_id);
            return;
        }
        self.unread.insert(m.channel_id);
        if m.mentions_everyone || m.mentions.contains(&self.me.id) {
            *self.mentioned.entry(m.channel_id).or_default() += 1;
        }
    }

    /// The last message of a channel changed. Whether its row did.
    pub(super) fn note_updated(&mut self, m: &Message) -> bool {
        let last = self.latest.get(&m.channel_id).is_some_and(|l| l.id == m.id);
        if last {
            self.note_latest(m);
        }
        last
    }

    /// A message was deleted: if it was its channel's last, the one before it is asked for.
    pub(super) fn note_deleted(&mut self, channel: ChannelId, id: MessageId, handle: &Handle) -> bool {
        let last = self.latest.get(&channel).is_some_and(|l| l.id == id);
        if last {
            self.latest.remove(&channel);
            self.fetch_latest_of(vec![channel], handle);
        }
        last
    }

    /// A channel's latest page landed, for its row or for the chat.
    pub(super) fn note_page(&mut self, id: ChannelId, page: &[Message]) {
        let Some(last) = page.last() else { return };
        self.note_latest(last);
        if self.viewing == Some(id) {
            self.read_all(id);
            return;
        }
        let Some(m) = missed(page, self.read.get(&id).copied(), self.me.id) else { return };
        self.mark_read(id, m.mark);
        if m.unread {
            self.unread.insert(id);
        }
        if m.mentions > 0 {
            let counted = self.mentioned.entry(id).or_default();
            *counted = (*counted).max(m.mentions);
        }
    }

    /// On each connection: what came to the text channels while there was none.
    pub(super) fn catch_up_channels(&self, handle: &Handle) {
        let text = self.channels.iter().filter(|c| c.kind == ChannelKind::Text && self.viewing != Some(c.id));
        self.fetch_latest_of(text.map(|c| c.id).collect(), handle);
    }

    fn fetch_latest_of(&self, channels: Vec<ChannelId>, handle: &Handle) {
        let (api, h, socket) = (self.api.clone(), handle.clone(), self.socket);
        crate::core::runtime().spawn(async move {
            for some in channels.chunks(AT_ONCE) {
                let pages = futures::future::join_all(some.iter().map(|id| api.messages(*id, None))).await;
                // One that can't be read (it has a password) has nothing to show.
                let landed: Vec<_> = some.iter().copied().zip(pages).filter_map(|(id, p)| Some((id, p.ok()?))).collect();
                h.update(move |e: &mut Engine| {
                    // Another server or connection by now: its own catch-up is the one that counts.
                    let Some(s) = e.session.as_mut().filter(|s| s.socket == socket && s.link == Link::Up) else { return };
                    for (id, page) in &landed {
                        s.note_page(*id, &page.messages);
                    }
                    e.mark();
                });
            }
        });
    }

    /// The last message of each channel, for the interface.
    pub(super) fn latest_state(&self) -> Value {
        let rows = self.latest.iter().map(|(id, l)| {
            let row = json!({
                "author": self.display_name(l.user_id, l.nickname.as_deref()),
                "mine": l.user_id == Some(self.me.id),
                "text": l.text,
                "at": l.at,
            });
            (id.to_string(), row)
        });
        Value::Object(rows.collect())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn message(id: MessageId, user: UserId, body: &str, mentions: &[UserId]) -> Message {
        let v = json!({ "id": id, "channelId": 1, "userId": user, "body": body, "mentions": mentions, "createdAt": id });
        serde_json::from_value(v).expect("a message")
    }

    #[test]
    fn the_first_time_here_history_is_not_news() {
        let page = [message(1, 2, "oi", &[]), message(2, 3, "oi", &[9])];
        assert_eq!(missed(&page, None, 9), Some(Missed { mark: 2, unread: false, mentions: 0 }));
        assert_eq!(missed(&[], Some(1), 9), None);
    }

    #[test]
    fn what_came_after_the_mark_is_news() {
        let page = [message(1, 2, "a", &[9]), message(2, 3, "b", &[9]), message(3, 3, "c", &[])];
        assert_eq!(missed(&page, Some(1), 9), Some(Missed { mark: 1, unread: true, mentions: 1 }));
        assert_eq!(missed(&page, Some(3), 9), Some(Missed { mark: 3, unread: false, mentions: 0 }));
    }

    #[test]
    fn answering_from_another_device_reads_what_came_before() {
        let page = [message(1, 2, "a", &[9]), message(2, 9, "minha", &[]), message(3, 2, "c", &[])];
        assert_eq!(missed(&page, Some(0), 9), Some(Missed { mark: 2, unread: true, mentions: 0 }));
    }

    #[test]
    fn a_preview_is_one_plain_line() {
        let users = HashMap::new();
        let names = Names { emojis: &[], users: &users, me: 9 };
        assert_eq!(preview(&message(1, 2, "Levo o **pudim**\noutra linha", &[]), &names), "Levo o pudim");
        assert_eq!(preview(&message(1, 2, "> citação\nresposta", &[]), &names), "citação");
        let mut file = message(1, 2, "", &[]);
        file.attachment_name = Some("foto.png".into());
        assert_eq!(preview(&file, &names), "📎 foto.png");
    }
}
