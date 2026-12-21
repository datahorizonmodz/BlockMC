// SPDX-License-Identifier: AGPL-3.0-or-later
// Host-only reference: write authored bytes through upstream LevelDB or read all
// logical records using its actual manifest/recovery/compression implementation.
#include <fstream>
#include <iostream>
#include <iterator>
#include <memory>
#include <stdexcept>
#include <string>
#include "leveldb/db.h"
#include "leveldb/iterator.h"
#include "leveldb/zlib_compressor.h"

static std::string decode(const std::string& hex) {
    if (hex.empty() || hex.size()%2 || hex.find_first_not_of("0123456789abcdef") != std::string::npos)
        throw std::runtime_error("invalid record key");
    std::string out;
    for (size_t i=0;i<hex.size();i+=2) out.push_back(static_cast<char>(std::stoi(hex.substr(i, 2), nullptr, 16)));
    return out;
}
static std::string encode(leveldb::Slice bytes) {
    static const char* digits="0123456789abcdef";
    std::string out; out.reserve(bytes.size()*2);
    for(size_t i=0;i<bytes.size();++i) {
        unsigned v=static_cast<unsigned char>(bytes.data()[i]);
        out.push_back(digits[v>>4]); out.push_back(digits[v&15]);
    }
    return out;
}
static void ok(const leveldb::Status& s) { if(!s.ok()) throw std::runtime_error(s.ToString()); }
int main(int argc, char** argv) { try {
    if(argc != 4) throw std::runtime_error("usage: reference write|dump|update DATABASE RECORD_FOLDER");
    const std::string mode=argv[1], records=argv[3];
    if(mode!="write" && mode!="dump" && mode!="update") throw std::runtime_error("invalid mode");
    leveldb::ZlibCompressorRaw raw; leveldb::ZlibCompressor wrapped;
    leveldb::Options o; o.create_if_missing=(mode=="write"); o.error_if_exists=(mode=="write");
    o.compressors[0]=&raw; o.compressors[1]=&wrapped; o.paranoid_checks=true;
    leveldb::DB* p=nullptr; ok(leveldb::DB::Open(o, argv[2], &p)); std::unique_ptr<leveldb::DB> db(p);
    if(mode=="write") {
        std::ifstream keys(records+"/keys"); if(!keys) throw std::runtime_error("keys input missing");
        leveldb::WriteOptions wo; wo.sync=true;
        std::string hex;
        while(std::getline(keys,hex)) {
            const auto key=decode(hex);
            std::ifstream in(records+"/"+hex, std::ios::binary);
            if(!in) throw std::runtime_error("record input missing");
            const std::string val{std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
            ok(db->Put(wo,key,val));
        }
        db->CompactRange(nullptr,nullptr); // native SSTables, not only a hand-built log
    } else if(mode=="update") {
        // Test newer log sequence replacing a compacted key and tombstoning another.
        std::ifstream in(records+"/player-count-eight.nbt",std::ios::binary);
        if(!in) throw std::runtime_error("replacement input missing");
        const std::string value{std::istreambuf_iterator<char>(in),std::istreambuf_iterator<char>()};
        leveldb::WriteOptions wo; wo.sync=true;
        ok(db->Put(wo,"~local_player",value));
        ok(db->Delete(wo,"blockmc:opaque"));
    } else {
        leveldb::ReadOptions ro; ro.verify_checksums=true;
        std::unique_ptr<leveldb::Iterator> it(db->NewIterator(ro));
        for(it->SeekToFirst();it->Valid();it->Next()) {
            std::ofstream file(records+"/"+encode(it->key()),std::ios::binary);
            if(!file.write(it->value().data(),static_cast<std::streamsize>(it->value().size())))
                throw std::runtime_error("record output failed");
        }
        ok(it->status());
    }
    return 0;
} catch(const std::exception& e) { std::cerr<<e.what()<<"\n";return 1; }}
