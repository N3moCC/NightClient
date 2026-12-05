use flate2::read::GzDecoder;
use std::fs;
use std::io::{Cursor, Read};
use std::path::Path;

const MAX_SERVERS_DAT_BYTES: u64 = 16 * 1024 * 1024;
const MAX_SAVED_SERVERS: usize = 256;
const MAX_NBT_DEPTH: usize = 512;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SavedServer {
    pub name: String,
    pub address: String,
}

pub fn read_servers_dat(instance_dir: &Path) -> Vec<SavedServer> {
    let path = instance_dir.join("servers.dat");
    let Ok(file) = fs::File::open(&path) else {
        return Vec::new();
    };
    let Ok(meta) = file.metadata() else {
        return Vec::new();
    };
    if !meta.is_file() || meta.len() > MAX_SERVERS_DAT_BYTES {
        return Vec::new();
    }
    let mut raw = Vec::new();
    if file
        .take(MAX_SERVERS_DAT_BYTES + 1)
        .read_to_end(&mut raw)
        .is_err()
        || raw.len() as u64 > MAX_SERVERS_DAT_BYTES
    {
        return Vec::new();
    }
    let bytes = if raw.starts_with(&[0x1F, 0x8B]) {
        let dec = GzDecoder::new(&raw[..]);
        let mut out = Vec::new();
        if dec
            .take(MAX_SERVERS_DAT_BYTES + 1)
            .read_to_end(&mut out)
            .is_err()
            || out.len() as u64 > MAX_SERVERS_DAT_BYTES
        {
            return Vec::new();
        }
        out
    } else {
        raw
    };
    parse_servers_nbt(&bytes).unwrap_or_default()
}

pub fn parse_servers_nbt(bytes: &[u8]) -> Option<Vec<SavedServer>> {
    let mut cur = Cursor::new(bytes);
    let root_tag = read_u8(&mut cur)?;
    if root_tag != 10 {
        return None;
    }
    let _root_name = read_string(&mut cur)?;
    let mut servers = Vec::new();

    loop {
        let tag = read_u8(&mut cur)?;
        if tag == 0 {
            break;
        }
        let name = read_string(&mut cur)?;
        if tag == 9 && name == "servers" {
            let elem_tag = read_u8(&mut cur)?;
            let count = read_i32(&mut cur)?;
            if elem_tag == 10 && count > 0 {
                let to_read = count.min(MAX_SAVED_SERVERS as i32);
                for _ in 0..to_read {
                    if let Some(srv) = read_server_compound(&mut cur, 2)? {
                        servers.push(srv);
                    }
                }
                if count > to_read {
                    break;
                }
            } else {
                skip_list_items(&mut cur, elem_tag, count, 1)?;
            }
        } else {
            skip_payload(&mut cur, tag, 1)?;
        }
    }

    Some(servers)
}

fn read_server_compound(cur: &mut Cursor<&[u8]>, depth: usize) -> Option<Option<SavedServer>> {
    if depth > MAX_NBT_DEPTH {
        return None;
    }
    let mut name = String::new();
    let mut ip = String::new();
    loop {
        let tag = read_u8(cur)?;
        if tag == 0 {
            break;
        }
        let field = read_string(cur)?;
        if tag == 8 && field == "name" {
            name = read_string(cur)?;
        } else if tag == 8 && field == "ip" {
            ip = read_string(cur)?;
        } else {
            skip_payload(cur, tag, depth + 1)?;
        }
    }
    if ip.trim().is_empty() {
        return Some(None);
    }
    if name.trim().is_empty() {
        name = ip.clone();
    }
    Some(Some(SavedServer { name, address: ip }))
}

enum SkipFrame {
    List { elem_tag: u8, remaining: usize },
    Compound,
}

fn skip_list_items(
    cur: &mut Cursor<&[u8]>,
    elem_tag: u8,
    count: i32,
    base_depth: usize,
) -> Option<()> {
    if count <= 0 {
        return Some(());
    }
    let count = count as usize;
    match elem_tag {
        0 => None,
        1 => skip_bytes(cur, count),
        2 => skip_bytes(cur, count.checked_mul(2)?),
        3 | 5 => skip_bytes(cur, count.checked_mul(4)?),
        4 | 6 => skip_bytes(cur, count.checked_mul(8)?),
        7..=12 => {
            if base_depth >= MAX_NBT_DEPTH {
                return None;
            }
            for _ in 0..count {
                skip_payload(cur, elem_tag, base_depth + 1)?;
            }
            Some(())
        }
        _ => None,
    }
}

fn skip_payload(cur: &mut Cursor<&[u8]>, initial_tag: u8, base_depth: usize) -> Option<()> {
    if base_depth > MAX_NBT_DEPTH {
        return None;
    }
    let mut stack: Vec<SkipFrame> = Vec::new();
    let mut next_tag = Some(initial_tag);

    loop {
        let tag = match next_tag.take() {
            Some(t) => t,
            None => match stack.last_mut() {
                None => return Some(()),
                Some(SkipFrame::List {
                    elem_tag,
                    remaining,
                }) => {
                    if *remaining == 0 {
                        stack.pop();
                        continue;
                    }
                    *remaining -= 1;
                    *elem_tag
                }
                Some(SkipFrame::Compound) => {
                    let t = read_u8(cur)?;
                    if t == 0 {
                        stack.pop();
                        continue;
                    }
                    let name_len = read_u16(cur)? as usize;
                    skip_bytes(cur, name_len)?;
                    t
                }
            },
        };

        match tag {
            1 => skip_bytes(cur, 1)?,
            2 => skip_bytes(cur, 2)?,
            3 | 5 => skip_bytes(cur, 4)?,
            4 | 6 => skip_bytes(cur, 8)?,
            7 => {
                let len = read_i32(cur)?.max(0) as usize;
                skip_bytes(cur, len)?;
            }
            8 => {
                let len = read_u16(cur)? as usize;
                skip_bytes(cur, len)?;
            }
            9 => {
                let elem = read_u8(cur)?;
                let len = read_i32(cur)?;
                if len <= 0 {
                    continue;
                }
                let count = len as usize;
                match elem {
                    0 => return None,
                    1 => skip_bytes(cur, count)?,
                    2 => skip_bytes(cur, count.checked_mul(2)?)?,
                    3 | 5 => skip_bytes(cur, count.checked_mul(4)?)?,
                    4 | 6 => skip_bytes(cur, count.checked_mul(8)?)?,
                    7..=12 => {
                        if base_depth + stack.len() + 1 > MAX_NBT_DEPTH {
                            return None;
                        }
                        stack.push(SkipFrame::List {
                            elem_tag: elem,
                            remaining: count,
                        });
                    }
                    _ => return None,
                }
            }
            10 => {
                if base_depth + stack.len() + 1 > MAX_NBT_DEPTH {
                    return None;
                }
                stack.push(SkipFrame::Compound);
            }
            11 => {
                let len = read_i32(cur)?.max(0) as usize;
                skip_bytes(cur, len.checked_mul(4)?)?;
            }
            12 => {
                let len = read_i32(cur)?.max(0) as usize;
                skip_bytes(cur, len.checked_mul(8)?)?;
            }
            _ => return None,
        }
    }
}

fn read_u8(cur: &mut Cursor<&[u8]>) -> Option<u8> {
    let mut b = [0u8; 1];
    cur.read_exact(&mut b).ok()?;
    Some(b[0])
}

fn read_u16(cur: &mut Cursor<&[u8]>) -> Option<u16> {
    let mut b = [0u8; 2];
    cur.read_exact(&mut b).ok()?;
    Some(u16::from_be_bytes(b))
}

fn read_i32(cur: &mut Cursor<&[u8]>) -> Option<i32> {
    let mut b = [0u8; 4];
    cur.read_exact(&mut b).ok()?;
    Some(i32::from_be_bytes(b))
}

fn read_string(cur: &mut Cursor<&[u8]>) -> Option<String> {
    let len = read_u16(cur)? as usize;
    let pos = cur.position() as usize;
    let end = pos.checked_add(len)?;
    let slice = cur.get_ref().get(pos..end)?;
    cur.set_position(end as u64);
    Some(String::from_utf8_lossy(slice).into_owned())
}

fn skip_bytes(cur: &mut Cursor<&[u8]>, n: usize) -> Option<()> {
    let pos = cur.position() as usize;
    let end = pos.checked_add(n)?;
    if end > cur.get_ref().len() {
        return None;
    }
    cur.set_position(end as u64);
    Some(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_valid_servers_dat_nbt() {
        let mut buf = Vec::new();
        buf.push(10);
        buf.extend_from_slice(&0u16.to_be_bytes());
        buf.push(9);
        buf.extend_from_slice(&7u16.to_be_bytes());
        buf.extend_from_slice(b"servers");
        buf.push(10);
        buf.extend_from_slice(&1i32.to_be_bytes());
        buf.push(8);
        buf.extend_from_slice(&4u16.to_be_bytes());
        buf.extend_from_slice(b"name");
        buf.extend_from_slice(&9u16.to_be_bytes());
        buf.extend_from_slice(b"HolyWorld");
        buf.push(8);
        buf.extend_from_slice(&2u16.to_be_bytes());
        buf.extend_from_slice(b"ip");
        buf.extend_from_slice(&15u16.to_be_bytes());
        buf.extend_from_slice(b"mc.holyworld.ru");
        buf.push(0);
        buf.push(0);

        let parsed = parse_servers_nbt(&buf).unwrap();
        assert_eq!(
            parsed,
            vec![SavedServer {
                name: "HolyWorld".into(),
                address: "mc.holyworld.ru".into()
            }]
        );
    }

    fn push_nbt_string(buf: &mut Vec<u8>, s: &str) {
        buf.extend_from_slice(&(s.len() as u16).to_be_bytes());
        buf.extend_from_slice(s.as_bytes());
    }

    fn push_server_entry(buf: &mut Vec<u8>, name: &str, ip: &str) {
        buf.push(8);
        push_nbt_string(buf, "name");
        push_nbt_string(buf, name);
        buf.push(8);
        push_nbt_string(buf, "ip");
        push_nbt_string(buf, ip);
        buf.push(0);
    }

    #[test]
    fn rejects_tag_end_nonempty_lists_without_hanging() {
        // Non-compound "servers" list with elem_tag = 0 (TAG_End) and count = i32::MAX.
        let mut buf = Vec::new();
        buf.push(10);
        push_nbt_string(&mut buf, "");
        buf.push(9);
        push_nbt_string(&mut buf, "servers");
        buf.push(0);
        buf.extend_from_slice(&i32::MAX.to_be_bytes());
        buf.push(0);
        assert_eq!(parse_servers_nbt(&buf), None);

        // Unrelated TAG_List with elem_tag = 0 and count = i32::MAX inside skip_payload.
        let mut buf2 = Vec::new();
        buf2.push(10);
        push_nbt_string(&mut buf2, "");
        buf2.push(9);
        push_nbt_string(&mut buf2, "bomb");
        buf2.push(0);
        buf2.extend_from_slice(&i32::MAX.to_be_bytes());
        buf2.push(0);
        assert_eq!(parse_servers_nbt(&buf2), None);

        // Canonical empty list (elem_tag = 0, count = 0) remains valid.
        let mut empty = Vec::new();
        empty.push(10);
        push_nbt_string(&mut empty, "");
        empty.push(9);
        push_nbt_string(&mut empty, "servers");
        empty.push(0);
        empty.extend_from_slice(&0i32.to_be_bytes());
        empty.push(0);
        assert_eq!(parse_servers_nbt(&empty), Some(Vec::new()));
    }

    #[test]
    fn rejects_deeply_nested_compounds_and_lists_without_stack_overflow() {
        let depth = 5_000usize;
        let mut nested_compounds = Vec::with_capacity(depth * 4 + 16);
        nested_compounds.push(10);
        push_nbt_string(&mut nested_compounds, "");
        for _ in 0..depth {
            nested_compounds.push(10);
            push_nbt_string(&mut nested_compounds, "a");
        }
        nested_compounds.extend(std::iter::repeat_n(0, depth + 1));
        assert_eq!(parse_servers_nbt(&nested_compounds), None);

        let mut nested_lists = Vec::with_capacity(depth * 5 + 16);
        nested_lists.push(10);
        push_nbt_string(&mut nested_lists, "");
        nested_lists.push(9);
        push_nbt_string(&mut nested_lists, "deep");
        for _ in 0..depth {
            nested_lists.push(9);
            nested_lists.extend_from_slice(&1i32.to_be_bytes());
        }
        nested_lists.push(1);
        nested_lists.extend_from_slice(&1i32.to_be_bytes());
        nested_lists.push(42);
        nested_lists.push(0);
        assert_eq!(parse_servers_nbt(&nested_lists), None);
    }

    #[test]
    fn handles_over_256_servers_and_mid_compound_errors_without_desync() {
        // 260 entries where entry #257 is truncated: first 256 valid servers are preserved.
        let mut buf = Vec::new();
        buf.push(10);
        push_nbt_string(&mut buf, "");
        buf.push(9);
        push_nbt_string(&mut buf, "servers");
        buf.push(10);
        buf.extend_from_slice(&260i32.to_be_bytes());
        for i in 0..256 {
            push_server_entry(&mut buf, &format!("S{i}"), &format!("s{i}.example.com"));
        }
        // Entry #257 starts with a nested "servers" list and is truncated.
        buf.push(9);
        push_nbt_string(&mut buf, "servers");

        let parsed = parse_servers_nbt(&buf).unwrap();
        assert_eq!(parsed.len(), 256);
        assert_eq!(parsed[0].address, "s0.example.com");
        assert_eq!(parsed[255].address, "s255.example.com");

        // Clean empty-IP entry is skipped without breaking subsequent entries.
        let mut with_empty = Vec::new();
        with_empty.push(10);
        push_nbt_string(&mut with_empty, "");
        with_empty.push(9);
        push_nbt_string(&mut with_empty, "servers");
        with_empty.push(10);
        push_nbt_string_list_skip_test(&mut with_empty);
        let parsed_empty = parse_servers_nbt(&with_empty).unwrap();
        assert_eq!(
            parsed_empty,
            vec![SavedServer {
                name: "Play".into(),
                address: "play.example.com".into()
            }]
        );

        // Mid-compound unknown tag aborts parsing instead of continuing from desynced cursor.
        let mut corrupt = Vec::new();
        corrupt.push(10);
        push_nbt_string(&mut corrupt, "");
        corrupt.push(9);
        push_nbt_string(&mut corrupt, "servers");
        corrupt.push(10);
        corrupt.extend_from_slice(&2i32.to_be_bytes());
        corrupt.push(99); // unknown tag mid-compound
        push_nbt_string(&mut corrupt, "bad");
        push_server_entry(&mut corrupt, "After", "after.example.com");
        corrupt.push(0);
        assert_eq!(parse_servers_nbt(&corrupt), None);
    }

    fn push_nbt_string_list_skip_test(buf: &mut Vec<u8>) {
        buf.extend_from_slice(&2i32.to_be_bytes());
        push_server_entry(buf, "Blank", "   ");
        push_server_entry(buf, "Play", "play.example.com");
        buf.push(0);
    }

    #[test]
    fn read_servers_dat_rejects_gzip_bomb_and_reads_valid_gzip() {
        use flate2::Compression;
        use flate2::write::GzEncoder;
        use std::io::Write;

        let dir = tempfile::tempdir().unwrap();

        // Valid gzipped servers.dat.
        let mut valid_nbt = Vec::new();
        valid_nbt.push(10);
        push_nbt_string(&mut valid_nbt, "");
        valid_nbt.push(9);
        push_nbt_string(&mut valid_nbt, "servers");
        valid_nbt.push(10);
        valid_nbt.extend_from_slice(&1i32.to_be_bytes());
        push_server_entry(&mut valid_nbt, "GzipSrv", "gz.example.com");
        valid_nbt.push(0);

        let mut enc = GzEncoder::new(Vec::new(), Compression::fast());
        enc.write_all(&valid_nbt).unwrap();
        let gz = enc.finish().unwrap();
        fs::write(dir.path().join("servers.dat"), &gz).unwrap();
        assert_eq!(
            read_servers_dat(dir.path()),
            vec![SavedServer {
                name: "GzipSrv".into(),
                address: "gz.example.com".into()
            }]
        );

        // Gzip bomb exceeding MAX_SERVERS_DAT_BYTES returns empty instead of OOM.
        let mut bomb_enc = GzEncoder::new(Vec::new(), Compression::fast());
        let chunk = vec![0u8; 64 * 1024];
        let chunks = (MAX_SERVERS_DAT_BYTES as usize / chunk.len()) + 4;
        for _ in 0..chunks {
            bomb_enc.write_all(&chunk).unwrap();
        }
        let bomb_gz = bomb_enc.finish().unwrap();
        assert!((bomb_gz.len() as u64) < 1024 * 1024);
        fs::write(dir.path().join("servers.dat"), &bomb_gz).unwrap();
        assert!(read_servers_dat(dir.path()).is_empty());
    }
}
