#include "../adapter/addon.cpp"
#include <cassert>
#include <iostream>
static unsigned made=0;
int main(int argc,char** argv){
    lize::Command cmd;
    std::string id=" abcdef0123456789abcdef01 ";
    assert(lize::parse("a 1001"+id+"spawn buffalo","a",1000,cmd));
    assert(!lize::parse("a 1001"+id+"spawn buffalo","b",1000,cmd));
    assert(!lize::parse("a 1001"+id+"spawn buffalo","a",1002,cmd));
    assert(!lize::parse("a 1001"+id+"spawn ../bad","a",1000,cmd));
    assert(!lize::parse("a 1001"+id+"spawn buffalo x","a",1000,cmd));
    KeroseneApiV1 mock={};
    mock.size=sizeof mock; mock.abi_major=1; mock.abi_minor=1;
    assert(kerosene_addon_init(&mock)==KEROSENE_UNSUPPORTED_ABI);
    mock.abi_minor=3;
    mock.notify=[](void*,const char*){};
    mock.register_tick=[](void*,KeroTickFn,void*)->int32_t{return KEROSENE_OK;};
    mock.model_key=[](void*,const char* model)->uint64_t{return std::string(model)=="buffalo"?7:0;};
    mock.model_kind=[](void*,uint64_t key)->int32_t{return key==7?KEROSENE_ENTITY_VEHICLE:-1;};
    mock.post_job=[](void*,const char*,KeroJobFn f,void* user)->int32_t{f(user);return KEROSENE_OK;};
    mock.get_player_position=[](void*,float* p)->int32_t{p[0]=10;p[1]=8;p[2]=3;p[3]=0;return KEROSENE_OK;};
    mock.spawn_vehicle=[](void*,uint64_t key,float x,float y,float z,float,uint64_t*)->int32_t{
        assert(key==7 && x==10 && y==16 && z==3);++made;return KEROSENE_OK;};
    assert(kerosene_addon_init(&mock)==KEROSENE_OK);
    if(argc==2 && std::string(argv[1])=="--mock-bridge"){
        if(!GetEnvironmentVariableW(L"LIZE_TEST_ONLY",nullptr,0)) return 3;
        const auto start=GetTickCount64();
        while(GetTickCount64()-start<12000 && made==0){tick(nullptr,0.016);Sleep(16);}
        return made==1?0:2;
    }
    cmd.action="spawn"; cmd.arg="buffalo";cmd.deadline=lize::millis()+4000;
    assert(std::string(dispatch(cmd))=="queued" && made==1);
    cmd.arg="invalid";
    assert(std::string(dispatch(cmd))=="invalid_model" && made==1);
    cmd.action="shell";
    assert(std::string(dispatch(cmd))=="unsupported");
    kerosene_addon_shutdown();
    std::cout<<"ABI, spawn, expiry, session, model and action tests passed.\n";
}
