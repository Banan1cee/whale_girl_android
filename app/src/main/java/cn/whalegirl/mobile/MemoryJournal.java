package cn.whalegirl.mobile;

import java.util.*;
import java.util.concurrent.*;

/** Queue journal work in the same order as the UI receives echo, clear and read.
 * Disk IO, decryption and retrieval never delay the accessibility service thread.
 * Only model workers wait for a snapshot. */
final class MemoryJournal {
    interface Disk {
        Set<String> keys();
        String read(String id) throws Exception;
        void write(String id,String json) throws Exception;
        void remove(String id) throws Exception;
    }
    private final Disk disk;
    private final ExecutorService serial;
    volatile boolean unavailable;
    MemoryJournal(Disk disk,ExecutorService serial){this.disk=disk;this.serial=serial;}
    private List<DialogueMemory.Turn> open(String id,long now) throws Exception {
        String json=disk.read(id);
        List<DialogueMemory.Turn> all=json.isEmpty()?new ArrayList<>():DialogueMemory.unpack(json);
        List<DialogueMemory.Turn> kept=DialogueMemory.bounded(all,now);
        if(kept.size()!=all.size()){
            if(kept.isEmpty())disk.remove(id);else disk.write(id,DialogueMemory.pack(kept));
        }
        return kept;
    }
    void retain(Set<String> scopes,long now){
        final Set<String> keep=new HashSet<>(scopes);
        serial.execute(()->{
            boolean failed=false;
            try{
                for(String id:disk.keys()){
                    try{if(keep.contains(id))open(id,now);else disk.remove(id);}
                    catch(Exception e){failed=true;}
                }
            }catch(Exception e){failed=true;}
            unavailable=failed;
        });
    }
    void forget(String id){
        serial.execute(()->{try{disk.remove(id);}catch(Exception e){unavailable=true;}});
    }
    Future<List<DialogueMemory.Turn>> read(String id,long now){
        return serial.submit(()->{
            try{return open(id,now);}
            catch(Exception e){unavailable=true;return Collections.<DialogueMemory.Turn>emptyList();}
        });
    }
    // Merge only the reviewed local replies, preserving any newer or richer
    // journal entry. Sorting and duplicate detection happen on the serial queue.
    Future<Integer> importRecent(String id,List<DialogueMemory.Turn> reviewed,long now){
        List<DialogueMemory.Turn> copy=new ArrayList<>(reviewed);
        return serial.submit(()->{
            try{
                List<DialogueMemory.Turn> records=open(id,now);
                List<DialogueMemory.Turn> added=new ArrayList<>();
                for(DialogueMemory.Turn item:copy){
                    if(!item.usable(now)||now-item.time>=DialogueMemory.DAY)continue;
                    boolean known=false;
                    for(DialogueMemory.Turn t:records){
                        if(t.time==item.time&&t.input.equals(item.input)&&t.output.equals(item.output)){
                            known=true;break;
                        }
                    }
                    if(!known){records.add(item);added.add(item);}
                }
                if(added.isEmpty())return 0;
                records.sort(Comparator.comparingLong(t->t.time));
                List<DialogueMemory.Turn> kept=DialogueMemory.bounded(records,now);
                added.retainAll(kept);
                if(!added.isEmpty())disk.write(id,DialogueMemory.pack(kept));
                return added.size();
            }catch(Exception e){unavailable=true;return -1;}
        });
    }
    void append(String id,DialogueMemory.Turn turn,long now){
        serial.execute(()->{
            try{
                if(!turn.usable(now))return;
                List<DialogueMemory.Turn> all=open(id,now);
                if(!all.isEmpty()){
                    DialogueMemory.Turn last=all.get(all.size()-1);
                    if(last.time==turn.time&&last.input.equals(turn.input)&&last.output.equals(turn.output))return;
                }
                all.add(turn);
                disk.write(id,DialogueMemory.pack(DialogueMemory.bounded(all,now)));
            }catch(Exception e){
                // Keep unreadable ciphertext intact. Never fall back to plaintext or another card.
                unavailable=true;
            }
        });
    }
}
