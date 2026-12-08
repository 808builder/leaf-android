/* Trusted-project preview: invoke native Perl with one validated job name.
 * Never execute a project-supplied script or forward arbitrary arguments. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <signal.h>
#include <sys/prctl.h>
static int valid_stem(const char *s) {
  if (!s || !*s || strlen(s)>120 || s[0]=='-' || s[0]=='.' || strstr(s,"..")) return 0;
  for (const char *p=s; *p; ++p)
    if (!((*p>='a'&&*p<='z')||(*p>='A'&&*p<='Z')||(*p>='0'&&*p<='9')||*p=='_'||*p=='-'||*p=='.')) return 0;
  return 1;
}
int main(int argc,char **argv){
  const char *perl=getenv("LEAF_BIBER_PERL"),*script=getenv("LEAF_BIBER_SCRIPT");
  const char *stem=getenv("LEAF_BIBER_STEM"),*marker=getenv("LEAF_BIBER_MARKER");
  if(!valid_stem(stem)||!perl||!script||!marker||perl[0]!='/'||script[0]!='/'||marker[0]!='/')return 64;
  char control[128];snprintf(control,sizeof(control),"%s.bcf",stem);
  if(argc!=2||(strcmp(argv[1],stem)&&strcmp(argv[1],control))){
    fprintf(stderr,"Unsupported Biber invocation: %d arguments\n",argc-1);return 65;
  }
  /* Cancel the child when its Tectonic parent dies. */
  pid_t parent=getppid();
  if(prctl(PR_SET_PDEATHSIG,SIGKILL)||getppid()!=parent)return 66;
  if(access(control,R_OK)!=0){perror("BCF");return 67;}
  FILE *f=fopen(marker,"wx");
  if(!f){perror("Biber invocation marker");return 68;}
  fprintf(f,"Leaf native Biber: %s\n",stem);
  if(fclose(f)!=0)return 69;
  char *const args[]={(char*)perl,(char*)script,(char*)stem,NULL};
  execv(perl,args);perror("native Biber exec");return 70;
}
