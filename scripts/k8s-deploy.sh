#!/usr/bin/env bash
# Build, load and deploy the system to the local kind cluster (spec S18).
# Rebuilds the named services (all four when none are named), loads their images into kind,
# applies infra/k8s, restarts the named Deployments so they run the new images, and waits for
# every pod to be ready. Needs docker, kind, kubectl, and a running cluster from README "Kubernetes".
#
# Usage: scripts/k8s-deploy.sh [service...]
#   service             bff, message-processor, subscriber-service or frontend
#   APP_IMAGE_TAG       image tag (default 0.1.0-SNAPSHOT, the tag in infra/k8s)
#   KIND_CLUSTER        kind cluster name (default message-delivery)
#   ROLLOUT_TIMEOUT     seconds to wait for each Deployment (default 300)
#
# Exit codes: 0 deployed and ready; 1 a step failed (the step is named on stderr).
set -euo pipefail
cd "$(dirname "$0")/.."

namespace=message-delivery
tag=${APP_IMAGE_TAG:-0.1.0-SNAPSHOT}
cluster=${KIND_CLUSTER:-message-delivery}
rollout_timeout=${ROLLOUT_TIMEOUT:-300}
node="$cluster-control-plane"
all_services=(bff message-processor subscriber-service frontend)
infra_images=(rabbitmq:4.4.1-management mongo:8.3.17 busybox:1.37)

fail() {
  echo "k8s deploy failed: $*" >&2
  exit 1
}

if [ "$#" -eq 0 ]; then
  services=("${all_services[@]}")
else
  services=("$@")
fi
for service in "${services[@]}"; do
  case " ${all_services[*]} " in
    *" $service "*) ;;
    *) fail "unknown service '$service' (expected one of: ${all_services[*]})" ;;
  esac
done

kind get clusters 2>/dev/null | grep -qx "$cluster" \
  || fail "no kind cluster named '$cluster' (create it first, see README \"Kubernetes\")"

echo "Building ${services[*]} with tag $tag"
for service in "${services[@]}"; do
  if [ "$service" = frontend ]; then
    docker build -t "message-delivery/frontend:$tag" frontend || fail "build image frontend"
  else
    # Gradle's build cache can restore the image step without rewriting the tag, so the old
    # image would be deployed. clean and --no-build-cache force the image to be built.
    ./gradlew ":$service:clean" ":$service:build" -x test --no-build-cache \
      -Dquarkus.container-image.build=true -Dquarkus.container-image.tag="$tag" \
      || fail "build image $service"
  fi
done

# The infra images are large, so they are loaded only when the node does not have them yet.
node_images=$(docker exec "$node" crictl images 2>/dev/null || true)
for image in "${infra_images[@]}"; do
  repo=${image%%:*}
  tagname=${image#*:}
  if ! grep -q "$repo[[:space:]]*$tagname" <<<"$node_images"; then
    echo "Loading $image into kind"
    docker image inspect "$image" >/dev/null 2>&1 || docker pull "$image" >/dev/null \
      || fail "pull $image on the host"
    kind load docker-image "$image" --name "$cluster" || fail "load $image into kind"
  fi
done

echo "Loading application images into kind"
for service in "${services[@]}"; do
  kind load docker-image "message-delivery/$service:$tag" --name "$cluster" \
    || fail "load message-delivery/$service:$tag into kind"
done

# The manifests carry 0.1.0-SNAPSHOT; only the message-delivery images get the chosen tag.
kubectl kustomize infra/k8s \
  | sed "s#\(message-delivery/[a-z-]*\):0\.1\.0-SNAPSHOT#\1:$tag#" \
  | kubectl apply -f - || fail "apply infra/k8s"

# Same tag as before means the Deployment spec does not change, so restart to pick up the new image.
for service in "${services[@]}"; do
  kubectl -n "$namespace" rollout restart "deployment/$service" || fail "restart $service"
done
# rollout status, not wait on pods: it ignores pods still terminating from the previous ReplicaSet.
for workload in $(kubectl -n "$namespace" get deployment,statefulset -o name); do
  kubectl -n "$namespace" rollout status "$workload" --timeout="${rollout_timeout}s" \
    || fail "$workload did not roll out within ${rollout_timeout}s"
done

echo "Deployed ${services[*]} with tag $tag"
kubectl -n "$namespace" get pods
