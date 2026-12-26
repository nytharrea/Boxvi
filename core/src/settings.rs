use serde_json::{json, Value};
use std::collections::HashMap;
#[derive(Clone, uniffi::Record)]
pub struct Field {
    pub key: String,
    pub label: String,
    pub kind: String,
    pub group: String,
    pub secret: bool,
    pub multiple: bool,
    pub choices: HashMap<String, String>,
}
#[derive(Clone, uniffi::Record, Default)]
pub struct SettingValue {
    pub text: String,
    pub checked: bool,
    pub selected: Vec<String>,
    pub summary: String,
}
#[derive(Clone, Default, uniffi::Record)]
pub struct Account {
    pub email: String,
    pub expires: String,
    pub settings: Option<HashMap<String, SettingValue>>,
}
pub(crate) fn text(v: &Value) -> String {
    match v {
        Value::String(s) => s.clone(),
        Value::Number(n) => n.to_string(),
        _ => String::new(),
    }
}
#[uniffi::export]
pub fn setting_fields() -> Vec<Field> {
    let list: Vec<Value> = serde_json::from_str(include_str!("settings.json")).unwrap();
    list.iter()
        .map(|v| Field {
            key: text(&v["key"]),
            label: text(&v["label"]),
            kind: text(&v["kind"]),
            group: text(&v["group"]),
            secret: v["secret"] == true,
            multiple: v["kind"] == "object"
                || (v["kind"] == "array" && v["key"] != "stremio_cache"),
            choices: serde_json::from_value(v["choices"].clone()).unwrap(),
        })
        .collect()
}
pub(crate) fn account(data: &Value) -> Account {
    let settings = data["settings"].as_object().map(|_| {
        setting_fields()
            .into_iter()
            .map(|f| {
                let v = &data["settings"][&f.key];
                let mut val = SettingValue::default();
                if v.is_null() {
                    val.summary = "Default".into()
                } else if f.secret {
                    val.summary = "Configured".into()
                } else {
                    val.text = text(v);
                    val.summary = match f.kind.as_str() {
                        "boolean" => {
                            val.checked = v == true;
                            if val.checked {
                                "On".into()
                            } else {
                                "Off".into()
                            }
                        }
                        "object" => {
                            val.selected = f
                                .choices
                                .keys()
                                .filter(|k| v[*k] == true)
                                .cloned()
                                .collect();
                            "Choose what to show".into()
                        }
                        "array" => {
                            val.selected = v.as_array().into_iter().flatten().map(text).collect();
                            val.text = val.selected.join(", ");
                            format!("{} selected", val.selected.len())
                        }
                        _ => {
                            val.selected = vec![val.text.clone()];
                            f.choices.get(&val.text).unwrap_or(&val.text).clone()
                        }
                    };
                }
                (f.key, val)
            })
            .collect()
    });
    Account {
        email: text(&data["email"]),
        expires: text(&data["expires"]),
        settings,
    }
}
pub(crate) fn patch(
    raw: &Value,
    key: &str,
    input: &str,
    checked: bool,
    chosen: &[String],
) -> Option<Value> {
    let f = setting_fields().into_iter().find(|f| f.key == key)?;
    let s = input.trim();
    let valid = |v: &str| f.choices.is_empty() || f.choices.contains_key(v);
    let value = match f.kind.as_str() {
        "boolean" => json!(checked),
        "object" => {
            let mut values = raw[key].as_object().cloned().unwrap_or_default();
            for name in f.choices.keys() {
                values.insert(name.clone(), json!(chosen.contains(name)));
            }
            Value::Object(values)
        }
        "array" if key == "subscribed_email_segments" => json!(s
            .split(',')
            .map(str::trim)
            .filter(|x| !x.is_empty())
            .collect::<Vec<_>>()),
        "array" => {
            if (key == "stremio_cache" && chosen.len() != 1) || !chosen.iter().all(|x| valid(x)) {
                return None;
            }
            json!(chosen
                .iter()
                .map(|x| x.parse::<u32>().ok())
                .collect::<Option<Vec<_>>>()?)
        }
        "integer" if valid(s) => json!(s.parse::<u64>().ok()?),
        _ if !s.is_empty() && valid(s) && f.kind != "integer" => json!(s),
        _ => return None,
    };
    let mut args = json!({(key):value});
    if value == true {
        match key {
            "stremio_only_your_media_streams" => {
                args["stremio_disable_your_media_streams"] = json!(false)
            }
            "stremio_disable_your_media_streams" => {
                args["stremio_only_your_media_streams"] = json!(false)
            }
            _ => {}
        }
    }
    Some(args)
}
#[test]
fn preferences() {
    assert_eq!(setting_fields().len(), 62);
    assert!(patch(&Value::Null, "stremio_cache", "", false, &[]).is_none());
    assert!(patch(&Value::Null, "bad", "test", true, &[]).is_none());
    assert_eq!(
        patch(
            &Value::Null,
            "stremio_only_your_media_streams",
            "",
            true,
            &[]
        )
        .unwrap()["stremio_disable_your_media_streams"],
        false
    );
    for f in setting_fields().into_iter().filter(|f| f.secret) {
        let a = account(&json!({"settings":{(f.key.clone()):"secret"}}));
        assert!(a.settings.unwrap()[&f.key].text.is_empty());
    }
}

#[uniffi::export]
pub fn find_fields(group: String, term: String) -> Vec<Field> {
    let t = term.trim().to_lowercase();
    setting_fields()
        .into_iter()
        .filter(|f| {
            (group.is_empty() || f.group == group)
                && (t.is_empty()
                    || f.group.to_lowercase().contains(&t)
                    || f.label.to_lowercase().contains(&t))
        })
        .collect()
}

#[derive(Clone, uniffi::Record)]
pub struct MenuItem {
    pub panel: String,
    pub description: String,
}
#[uniffi::export]
pub fn setting_groups() -> Vec<MenuItem> {
    let fields = setting_fields();
    let mut groups = Vec::<MenuItem>::new();
    for field in &fields {
        if groups.iter().any(|row| row.panel == field.group) {
            continue;
        }
        let description = fields
            .iter()
            .filter(|f| f.group == field.group)
            .take(2)
            .map(|f| f.label.as_str())
            .collect::<Vec<_>>()
            .join(" · ");
        groups.push(MenuItem {
            panel: field.group.clone(),
            description,
        });
    }
    groups
}
#[uniffi::export]
pub fn device_menu(query: String) -> Vec<MenuItem> {
    let term = query.trim().to_lowercase();
    [
        ("Appearance", "App icon, theme and layout"),
        ("Player & media", "Movie posters and continue watching"),
        ("Device downloads", "Save location and transfer status"),
        ("Activity updates", "Automatic refresh"),
        ("Privacy Policy", "How Boxvi handles your data"),
        ("License and source code", "Boxvi and the GNU GPL"),
    ]
    .into_iter()
    .filter(|(panel, desc)| format!("{panel} {desc}").to_lowercase().contains(&term))
    .map(|(panel, desc)| MenuItem {
        panel: panel.into(),
        description: desc.into(),
    })
    .collect()
}

#[test]
fn menus() {
    assert_eq!(setting_groups().len(), 7);
    assert_eq!(
        device_menu(String::new()).last().unwrap().panel,
        "License and source code"
    );
    assert_eq!(device_menu("privacy".into())[0].panel, "Privacy Policy");
    assert_eq!(device_menu("POSTERS".into())[0].panel, "Player & media");
    assert!(find_fields("WebDAV".into(), "Stremio".into()).is_empty());
}

#[uniffi::export]
pub fn choose_setting(field: Field, mut draft: SettingValue, id: String) -> SettingValue {
    if !field.choices.contains_key(&id) {
        return draft;
    }
    if !field.multiple {
        draft.text = id.clone();
        draft.selected = vec![id];
    } else if draft.selected.contains(&id) {
        draft.selected.retain(|k| k != &id);
    } else {
        draft.selected.push(id)
    }
    draft
}
#[test]
fn choices_follow_schema() {
    for multiple in [false, true] {
        let f = setting_fields()
            .into_iter()
            .find(|f| f.multiple == multiple && !f.choices.is_empty())
            .unwrap();
        let id = f.choices.keys().next().unwrap().clone();
        let draft = choose_setting(f.clone(), SettingValue::default(), id.clone());
        assert_eq!(draft.selected.len(), 1);
        let draft = choose_setting(f, draft, id.clone());
        assert_eq!(draft.selected.is_empty(), multiple);
        if !multiple {
            assert_eq!(draft.text, id)
        }
    }
}
