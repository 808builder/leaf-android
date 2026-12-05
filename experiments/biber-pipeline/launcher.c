/* Fixed synthetic-fixture launcher. NOT for user-supplied projects.
 * Only the single expected Biber job is accepted, never arbitrary flags.
 * All code is installed in the APK native directory. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
int main(int argc,char **argv) {
  const char *perl=getenv("LEAF_FIXTURE_PERL");
  const char *biber=getenv("LEAF_FIXTURE_BIBER");
  const char *marker=getenv("LEAF_FIXTURE_MARKER");
  if(argc!=2 || (strcmp(argv[1],"paper") && strcmp(argv[1],"paper.bcf")) ||
      !perl || !biber || !marker || perl[0]!='/' || biber[0]!='/' || marker[0]!='/') {
    fprintf(stderr,"Unexpected fixture launcher invocation (%d arguments)\n",argc-1);
    return 64;
  }
  FILE *f=fopen(marker,"wx");
  if(!f){perror("launcher marker");return 65;}
  fputs("native fixture Biber\n",f);
  if(fclose(f)){perror("marker close");return 65;}
  char *const args[]={(char *)perl,(char *)biber,"paper",NULL};
  execv(perl,args);
  perror("exec native Perl");
  return 66;
}
