package com.carepay.demo.security;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Optional;
import java.util.Set;

import com.authzed.api.v1.CheckPermissionRequest;
import com.authzed.api.v1.CheckPermissionResponse;
import com.authzed.api.v1.Consistency;
import com.authzed.api.v1.LookupResourcesRequest;
import com.authzed.api.v1.LookupResourcesResponse;
import com.authzed.api.v1.ObjectReference;
import com.authzed.api.v1.Relationship;
import com.authzed.api.v1.RelationshipUpdate;
import com.authzed.api.v1.SubjectReference;
import com.authzed.api.v1.WriteRelationshipsRequest;
import com.authzed.api.v1.WriteRelationshipsResponse;
import com.authzed.api.v1.PermissionsServiceGrpc;
import com.authzed.grpcutil.BearerToken;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class SpiceDBClient implements ZanzibarClient {

    private final PermissionsServiceGrpc.PermissionsServiceBlockingStub permissionsService;

    private final String userSubjectType;

    public SpiceDBClient(final SpiceDBProperties spiceDBProperties, final ObjectProvider<SpiceDBConnectionDetails> connectionDetails) {
        final String target = connectionDetails.getIfAvailable(() -> spiceDBProperties::host).getTarget();
        final ManagedChannelBuilder<?> managedChannelBuilder = ManagedChannelBuilder.forTarget(target);
        if (spiceDBProperties.useSsl()) {
            managedChannelBuilder.useTransportSecurity();
        } else {
            managedChannelBuilder.usePlaintext();
        }
        final ManagedChannel channel = managedChannelBuilder.build();
        final BearerToken bearerToken = new BearerToken(spiceDBProperties.token());
        permissionsService = PermissionsServiceGrpc.newBlockingStub(channel).withCallCredentials(bearerToken);
        userSubjectType = Optional.ofNullable(spiceDBProperties.userSubjectType()).orElse("user");
    }

    public String addRelation(final String resourceType, final Object resourceId, final String relation, final String subjectType, final Object subjectId) {
        WriteRelationshipsRequest writeRelationshipsRequest = WriteRelationshipsRequest.newBuilder()
                .addUpdates(
                        RelationshipUpdate.newBuilder()
                                .setOperation(RelationshipUpdate.Operation.OPERATION_CREATE)
                                .setRelationship(
                                        Relationship.newBuilder()
                                                .setResource(
                                                        ObjectReference.newBuilder()
                                                                .setObjectType(resourceType)
                                                                .setObjectId(resourceId.toString())
                                                                .build())
                                                .setRelation(relation)
                                                .setSubject(
                                                        SubjectReference.newBuilder()
                                                                .setObject(
                                                                        ObjectReference.newBuilder()
                                                                                .setObjectType(subjectType)
                                                                                .setObjectId(subjectId.toString())
                                                                                .build())
                                                                .build())
                                                .build())
                                .build())
                        .build();
        WriteRelationshipsResponse writeRelationshipsResponse = permissionsService.writeRelationships(writeRelationshipsRequest);
        return writeRelationshipsResponse.getWrittenAt().getToken();
    }

    public boolean checkPermission(String resourceType, Object resourceId, String permission, String subjectType, Object subjectId) {
        final CheckPermissionRequest request = CheckPermissionRequest.newBuilder()
                .setConsistency(Consistency.newBuilder().setMinimizeLatency(true).build())
                .setResource(ObjectReference.newBuilder().setObjectType(resourceType).setObjectId(resourceId.toString()).build())
                .setSubject(SubjectReference.newBuilder().setObject(ObjectReference.newBuilder().setObjectType(subjectType).setObjectId(subjectId.toString()).build()).build())
                .setPermission(permission)
                .build();

        final CheckPermissionResponse response = permissionsService.checkPermission(request);
        return response.getPermissionship() == CheckPermissionResponse.Permissionship.PERMISSIONSHIP_HAS_PERMISSION;
    }

    public boolean checkPermission(Authentication authentication, String resourceType, Object resourceId, String permission) {
        return checkPermission(resourceType, resourceId, permission, userSubjectType, authentication.getName());
    }

    @Override
    public Set<String> getAllowedResources(String resourceType, String permission, String subjectType, Object subjectId) {
        final LookupResourcesRequest lookupResourcesRequest = LookupResourcesRequest.newBuilder()
                .setConsistency(Consistency.newBuilder().setMinimizeLatency(true).build())
                .setResourceObjectType(resourceType)
                .setSubject(SubjectReference.newBuilder().setObject(ObjectReference.newBuilder().setObjectType(subjectType).setObjectId(subjectId.toString()).build()).build())
                .setPermission(permission)
                .build();
        final Set<String> resources = new HashSet<>();
        final Iterator<LookupResourcesResponse> responseIterator = permissionsService.lookupResources(lookupResourcesRequest);
        while (responseIterator.hasNext()) {
            resources.add(responseIterator.next().getResourceObjectId());
        }
        return resources;
    }

    @Override
    public Set<String> getAllowedResources(Authentication authentication, String resourceType, String permission) {
        return getAllowedResources(resourceType, permission, userSubjectType, authentication.getName());
    }

    @Override
    public Set<String> getAllowedResources(String resourceType, String permission) {
        return getAllowedResources(SecurityContextHolder.getContext().getAuthentication(), resourceType, permission);
    }
}
